package com.pavelet.client.session;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BlueprintProgressTrackerTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void resetTracker() {
        BlueprintProgressTracker.reset();
    }

    @Test
    @DisplayName("evaluateProgress counts built vs remaining blocks and respects chunk-loaded guard")
    void testEvaluateProgressAndChunkGuard() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        BlockPos p3 = new BlockPos(2, 64, 0);
        BlockPos p4 = new BlockPos(3, 64, 0);

        Map<BlockPos, BlockState> planned = Map.of(
                p1, Blocks.DIRT_PATH.defaultBlockState(),
                p2, Blocks.COBBLESTONE.defaultBlockState(),
                p3, Blocks.GRAVEL.defaultBlockState(),
                p4, Blocks.COARSE_DIRT.defaultBlockState()
        );

        Map<BlockPos, BlockState> world = new HashMap<>();
        world.put(p1, Blocks.DIRT_PATH.defaultBlockState());
        world.put(p2, Blocks.COBBLESTONE.defaultBlockState());
        world.put(p3, Blocks.GRASS_BLOCK.defaultBlockState());
        world.put(p4, Blocks.GRASS_BLOCK.defaultBlockState());

        // Partial progress: 2/4 = 50%
        var partial = BlueprintProgressTracker.evaluateProgress(planned, pos -> true, world::get);
        assertThat(partial.builtBlocks()).isEqualTo(2);
        assertThat(partial.totalBlocks()).isEqualTo(4);
        assertThat(partial.remainingBlocks()).isEqualTo(2);
        assertThat(partial.percentage()).isEqualTo(50);
        assertThat(partial.isFullyBuilt()).isFalse();

        // Finish all 4 blocks
        world.put(p3, Blocks.GRAVEL.defaultBlockState());
        world.put(p4, Blocks.COARSE_DIRT.defaultBlockState());

        var complete = BlueprintProgressTracker.evaluateProgress(planned, pos -> true, world::get);
        assertThat(complete.builtBlocks()).isEqualTo(4);
        assertThat(complete.remainingBlocks()).isEqualTo(0);
        assertThat(complete.percentage()).isEqualTo(100);
        assertThat(complete.isFullyBuilt()).isTrue();

        // Unloaded chunk prevents false completion
        var unloaded = BlueprintProgressTracker.evaluateProgress(planned, pos -> !pos.equals(p4), world::get);
        assertThat(unloaded.allChunksLoaded()).isFalse();
        assertThat(unloaded.isFullyBuilt()).isFalse();

        // Empty planned map never reports fully built
        var empty = BlueprintProgressTracker.evaluateProgress(Map.of(), pos -> true, world::get);
        assertThat(empty.totalBlocks()).isEqualTo(0);
        assertThat(empty.isFullyBuilt()).isFalse();
    }

    @Test
    @DisplayName("updateCompletionDebounce requires 3 consecutive complete ticks while locked and resets on revert")
    void testCompletionDebounceStability() {
        var complete = new BlueprintProgressTracker.ProgressSnapshot(10, 10, true);
        var reverted = new BlueprintProgressTracker.ProgressSnapshot(9, 10, true);

        // Never completes while stencil is unlocked
        for (int i = 0; i < 5; i++) {
            assertThat(BlueprintProgressTracker.updateCompletionDebounce(false, complete)).isFalse();
        }
        assertThat(BlueprintProgressTracker.getConsecutiveCompleteTicks()).isEqualTo(0);

        // Two complete ticks followed by a server revert must reset debounce counter
        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, complete)).isFalse();
        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, complete)).isFalse();
        assertThat(BlueprintProgressTracker.getConsecutiveCompleteTicks()).isEqualTo(2);

        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, reverted)).isFalse();
        assertThat(BlueprintProgressTracker.getConsecutiveCompleteTicks()).isEqualTo(0);

        // Three consecutive stable complete ticks trigger completion cleanly and reset counter
        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, complete)).isFalse();
        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, complete)).isFalse();
        assertThat(BlueprintProgressTracker.updateCompletionDebounce(true, complete)).isTrue();
        assertThat(BlueprintProgressTracker.getConsecutiveCompleteTicks()).isEqualTo(0);
    }

    @Test
    @DisplayName("formatLockedProgress formats built/total blocks and percentage clearly")
    void testFormatLockedProgress() {
        var snap = new BlueprintProgressTracker.ProgressSnapshot(8, 12, true);
        assertThat(BlueprintProgressTracker.formatLockedProgress(snap).getString())
                .contains("Progress:").contains("8/12").contains("(67%)");
    }

    @Test
    @DisplayName("isBlockMatchingTarget accepts rotated pillars and snowy variants for default block targets")
    void testIsBlockMatchingTargetRotatedPillarsAndSnowyVariants() {
        BlockState defaultBasalt = Blocks.BASALT.defaultBlockState();
        BlockState sidewaysBasalt = defaultBasalt.setValue(
                RotatedPillarBlock.AXIS,
                Direction.Axis.X
        );
        BlockState defaultGrass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState snowyGrass = defaultGrass.setValue(
                BlockStateProperties.SNOWY,
                true
        );

        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(defaultBasalt, defaultBasalt)).isTrue();
        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(sidewaysBasalt, defaultBasalt)).isTrue();
        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(snowyGrass, defaultGrass)).isTrue();
        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(Blocks.COBBLESTONE.defaultBlockState(), defaultBasalt)).isFalse();
        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(null, defaultBasalt)).isFalse();
        assertThat(BlueprintProgressTracker.isBlockMatchingTarget(defaultBasalt, null)).isFalse();

        BlockPos p1 = new BlockPos(0, 64, 0);
        var snap = BlueprintProgressTracker.evaluateProgress(
                Map.of(p1, defaultBasalt),
                pos -> true,
                pos -> sidewaysBasalt
        );
        assertThat(snap.isFullyBuilt()).isTrue();
    }
}
