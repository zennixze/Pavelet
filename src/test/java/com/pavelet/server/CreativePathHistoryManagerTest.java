package com.pavelet.server;

import com.pavelet.server.history.BlockChangeSnapshot;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.history.PathChangeSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreativePathHistoryManagerTest {

    private CreativePathHistoryManager manager;
    private UUID playerId;
    private ResourceKey<Level> dimension;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        manager = CreativePathHistoryManager.getInstance();
        manager.clearAll();
        playerId = UUID.randomUUID();
        dimension = Level.OVERWORLD;
    }

    private PathChangeSet createSampleChangeSet(int blockCount) {
        BlockPos pos1 = new BlockPos(10, 64, 10);
        BlockChangeSnapshot snap = new BlockChangeSnapshot(
                pos1,
                Blocks.GRASS_BLOCK.defaultBlockState(),
                Blocks.DIRT_PATH.defaultBlockState()
        );
        return new PathChangeSet(playerId, dimension, List.of(snap), System.currentTimeMillis());
    }

    @Test
    @DisplayName("Initial history is empty")
    void testInitialHistoryEmpty() {
        assertThat(manager.canUndo(playerId)).isFalse();
        assertThat(manager.canRedo(playerId)).isFalse();
        assertThat(manager.getUndoCount(playerId)).isEqualTo(0);
        assertThat(manager.getRedoCount(playerId)).isEqualTo(0);
    }

    @Test
    @DisplayName("recordChangeSet adds to undo stack and clears redo stack")
    void testRecordChangeSet() {
        PathChangeSet changeSet = createSampleChangeSet(1);
        manager.recordChangeSet(playerId, changeSet);

        assertThat(manager.canUndo(playerId)).isTrue();
        assertThat(manager.getUndoCount(playerId)).isEqualTo(1);
        assertThat(manager.canRedo(playerId)).isFalse();
    }

    @Test
    @DisplayName("recordChangeSet enforces FIFO limit of 10 operations")
    void testFifoLimitOf10() {
        for (int i = 1; i <= 15; i++) {
            PathChangeSet changeSet = createSampleChangeSet(i);
            manager.recordChangeSet(playerId, changeSet);
        }

        assertThat(manager.getUndoCount(playerId)).isEqualTo(10);
    }

    @Test
    @DisplayName("clearHistory removes player history completely")
    void testClearHistory() {
        manager.recordChangeSet(playerId, createSampleChangeSet(1));
        assertThat(manager.canUndo(playerId)).isTrue();

        manager.clearHistory(playerId);
        assertThat(manager.canUndo(playerId)).isFalse();
        assertThat(manager.getUndoCount(playerId)).isEqualTo(0);
    }

    @Test
    @DisplayName("Isolated history across multiple players")
    void testMultiplePlayersIsolation() {
        UUID player2 = UUID.randomUUID();
        manager.recordChangeSet(playerId, createSampleChangeSet(1));
        manager.recordChangeSet(player2, createSampleChangeSet(2));
        manager.recordChangeSet(player2, createSampleChangeSet(3));

        assertThat(manager.getUndoCount(playerId)).isEqualTo(1);
        assertThat(manager.getUndoCount(player2)).isEqualTo(2);

        manager.clearHistory(playerId);
        assertThat(manager.getUndoCount(playerId)).isEqualTo(0);
        assertThat(manager.getUndoCount(player2)).isEqualTo(2);
    }

    @Test
    @DisplayName("sortForUndo orders snapshots by ascending Y coordinate so supporting ground is restored before foliage")
    void testSortForUndoAscendingY() {
        BlockPos groundPos = new BlockPos(10, 64, 10);
        BlockPos foliagePos = new BlockPos(10, 65, 10);
        BlockPos subGroundPos = new BlockPos(10, 63, 10);

        BlockChangeSnapshot ground = new BlockChangeSnapshot(
                groundPos,
                Blocks.GRASS_BLOCK.defaultBlockState(),
                Blocks.DIRT_PATH.defaultBlockState()
        );
        BlockChangeSnapshot foliage = new BlockChangeSnapshot(
                foliagePos,
                Blocks.POPPY.defaultBlockState(),
                Blocks.AIR.defaultBlockState()
        );
        BlockChangeSnapshot subGround = new BlockChangeSnapshot(
                subGroundPos,
                Blocks.DIRT.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState()
        );

        // Input with mixed / foliage-first order
        List<BlockChangeSnapshot> unordered = List.of(foliage, ground, subGround);
        List<BlockChangeSnapshot> sorted = CreativePathHistoryManager.sortForUndo(unordered);

        assertThat(sorted).containsExactly(subGround, ground, foliage);
        assertThat(sorted.get(0).pos().getY()).isEqualTo(63);
        assertThat(sorted.get(1).pos().getY()).isEqualTo(64);
        assertThat(sorted.get(2).pos().getY()).isEqualTo(65);
    }

    @Test
    @DisplayName("sortForRedo orders snapshots by descending Y coordinate so foliage is cleared before ground is paved")
    void testSortForRedoDescendingY() {
        BlockPos groundPos = new BlockPos(10, 64, 10);
        BlockPos foliagePos = new BlockPos(10, 65, 10);
        BlockPos subGroundPos = new BlockPos(10, 63, 10);

        BlockChangeSnapshot ground = new BlockChangeSnapshot(
                groundPos,
                Blocks.GRASS_BLOCK.defaultBlockState(),
                Blocks.DIRT_PATH.defaultBlockState()
        );
        BlockChangeSnapshot foliage = new BlockChangeSnapshot(
                foliagePos,
                Blocks.POPPY.defaultBlockState(),
                Blocks.AIR.defaultBlockState()
        );
        BlockChangeSnapshot subGround = new BlockChangeSnapshot(
                subGroundPos,
                Blocks.DIRT.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState()
        );

        // Input with ground-first order
        List<BlockChangeSnapshot> unordered = List.of(subGround, ground, foliage);
        List<BlockChangeSnapshot> sorted = CreativePathHistoryManager.sortForRedo(unordered);

        assertThat(sorted).containsExactly(foliage, ground, subGround);
        assertThat(sorted.get(0).pos().getY()).isEqualTo(65);
        assertThat(sorted.get(1).pos().getY()).isEqualTo(64);
        assertThat(sorted.get(2).pos().getY()).isEqualTo(63);
    }

    @Test
    @DisplayName("sortForUndo and sortForRedo preserve relative order for identical Y coordinates")
    void testSortingPreservesOrderForSameY() {
        BlockPos posA = new BlockPos(10, 64, 10);
        BlockPos posB = new BlockPos(11, 64, 10);
        BlockPos posC = new BlockPos(12, 64, 10);

        BlockChangeSnapshot snapA = new BlockChangeSnapshot(posA, Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState());
        BlockChangeSnapshot snapB = new BlockChangeSnapshot(posB, Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState());
        BlockChangeSnapshot snapC = new BlockChangeSnapshot(posC, Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState());

        List<BlockChangeSnapshot> list = List.of(snapA, snapB, snapC);
        List<BlockChangeSnapshot> undoSorted = CreativePathHistoryManager.sortForUndo(list);
        List<BlockChangeSnapshot> redoSorted = CreativePathHistoryManager.sortForRedo(list);

        assertThat(undoSorted).containsExactly(snapA, snapB, snapC);
        assertThat(redoSorted).containsExactly(snapA, snapB, snapC);
    }

    @Test
    @DisplayName("sortForUndo and sortForRedo safely handle null and empty lists")
    void testSortEdgeCases() {
        assertThat(CreativePathHistoryManager.sortForUndo(null)).isEmpty();
        assertThat(CreativePathHistoryManager.sortForRedo(null)).isEmpty();
        assertThat(CreativePathHistoryManager.sortForUndo(List.of())).isEmpty();
        assertThat(CreativePathHistoryManager.sortForRedo(List.of())).isEmpty();

        BlockChangeSnapshot snap = new BlockChangeSnapshot(
                new BlockPos(0, 64, 0),
                Blocks.STONE.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState()
        );
        assertThat(CreativePathHistoryManager.sortForUndo(List.of(snap))).containsExactly(snap);
        assertThat(CreativePathHistoryManager.sortForRedo(List.of(snap))).containsExactly(snap);
    }

    @Test
    @DisplayName("UndoRedoResult reports structured statuses and resolveTargetLevel never falls back across dimensions")
    void testUndoRedoResultAndResolveTargetLevelNullSafety() {
        var emptyUndo = manager.undoWithResult(null);
        assertThat(emptyUndo.status()).isEqualTo(CreativePathHistoryManager.Status.EMPTY);
        assertThat(emptyUndo.isSuccess()).isFalse();

        var emptyRedo = manager.redoWithResult(null);
        assertThat(emptyRedo.status()).isEqualTo(CreativePathHistoryManager.Status.EMPTY);
        assertThat(emptyRedo.isSuccess()).isFalse();

        assertThat(CreativePathHistoryManager.resolveTargetLevel(null, createSampleChangeSet(1))).isNull();
    }
}
