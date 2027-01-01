package com.pavelet.generator;

import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.scanner.TestWorld;
import com.pavelet.server.history.BlockChangeSnapshot;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.history.PathChangeSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class PathBuildTaskTest {

    private TestWorld world;
    private UUID playerId;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 64)
                .build();
        for (Item item : BuiltInRegistries.ITEM) {
            Holder.Reference<Item> holder = item.builtInRegistryHolder();
            if (holder != null && !holder.areComponentsBound()) {
                holder.bindComponents(defaultComponents);
            }
        }
    }

    @BeforeEach
    void setUp() {
        world = new TestWorld();
        playerId = UUID.randomUUID();
        CreativePathHistoryManager.getInstance().clearAll();
        PathBuildQueue.getInstance().clear();
    }

    @Test
    @DisplayName("Creative PathBuildTask commits recorded changes to CreativePathHistoryManager on completion")
    void testCreativeTaskRecordsHistoryOnCompletion() {
        BlockPos ground = new BlockPos(10, 64, 10);
        BlockPos foliage = new BlockPos(10, 65, 10);

        world.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(foliage, Blocks.FERN.defaultBlockState());

        Map<BlockPos, BlockState> targetStates = Map.of(ground, Blocks.COBBLESTONE.defaultBlockState());
        Map<BlockPos, List<BlockPos>> foliageMap = Map.of(ground, List.of(foliage));

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(targetStates)
                .foliage(foliageMap)
                .creative(true)
                .build();
        task.executeBatch(world, null, null, 10);

        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(ground)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(foliage)).isEqualTo(Blocks.AIR.defaultBlockState());

        CreativePathHistoryManager history = CreativePathHistoryManager.getInstance();
        assertThat(history.canUndo(playerId)).isTrue();
        assertThat(history.getUndoCount(playerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Survival PathBuildTask does not record history in CreativePathHistoryManager")
    void testSurvivalTaskDoesNotRecordHistory() {
        BlockPos ground = new BlockPos(20, 64, 20);
        world.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());

        Map<BlockPos, BlockState> targetStates = Map.of(ground, Blocks.DIRT_PATH.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(targetStates)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        task.executeBatch(world, null, null, 10);

        assertThat(task.isComplete()).isTrue();
        CreativePathHistoryManager history = CreativePathHistoryManager.getInstance();
        assertThat(history.canUndo(playerId)).isFalse();
        assertThat(history.getUndoCount(playerId)).isEqualTo(0);
    }

    @Test
    @DisplayName("Blocked positions refund upfront deducted materials and do not inflate progress counts")
    void testBlockedPositionRefundsTrackedMaterialAndExcludesFromProgress() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos blocked = new BlockPos(1, 64, 0);
        BlockPos p3 = new BlockPos(2, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(blocked, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p3, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(
                p1, Blocks.COBBLESTONE.defaultBlockState(),
                blocked, Blocks.COBBLESTONE.defaultBlockState(),
                p3, Blocks.COBBLESTONE.defaultBlockState()
        );

        PathBuildTask task = new PathBuildTask(PathBuildTask.builder(playerId)
                .positions(List.of(p1, blocked, p3))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .dimension(Level.OVERWORLD)
        ) {
            @Override
            protected boolean isPositionBlocked(LevelAccessor w, ServerLevel sl, ServerPlayer sp, BlockPos pos, BlockState targetState) {
                return Set.of(blocked).contains(pos);
            }
        };

        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        Map<BlockPos, Item> perPosReqs = task.computeRequiredMaterialsByPosition(world);
        Map<Item, Integer> reqs = task.getRequiredMaterials(world);
        assertThat(reqs).containsEntry(Items.COBBLESTONE, 3);
        assertThat(InventoryValidator.deductBatch(inventory, reqs)).isTrue();
        task.recordUpfrontDeductions(perPosReqs);
        assertThat(InventoryValidator.countItem(inventory, Items.COBBLESTONE)).isEqualTo(2);

        int placed = task.executeBatch(world, inventory, ItemStack.EMPTY, 10);

        assertThat(placed).isEqualTo(2);
        assertThat(task.isComplete()).isTrue();
        assertThat(task.getSkippedCount()).isEqualTo(1);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(2);
        assertThat(task.getEffectiveTotalBlocks()).isEqualTo(2);
        assertThat(task.getTotalBlocks()).isEqualTo(3);

        assertThat(world.getBlockState(p1)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(blocked)).isEqualTo(Blocks.DIRT.defaultBlockState());
        assertThat(world.getBlockState(p3)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        // 2 remaining + 1 refunded from blocked position = 3
        assertThat(InventoryValidator.countItem(inventory, Items.COBBLESTONE)).isEqualTo(3);
    }

    @Test
    @DisplayName("Task refuses execution in mismatched dimension and tracked refund prevents cross-dimension dirt dupe")
    void testDimensionMismatchBlocksExecutionAndTrackedRefundPreventsDupe() {
        BlockPos freePathPos = new BlockPos(0, 64, 0);
        BlockPos paidCobblePos = new BlockPos(1, 64, 0);
        world.setBlockState(freePathPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(paidCobblePos, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(
                freePathPos, Blocks.DIRT_PATH.defaultBlockState(),
                paidCobblePos, Blocks.COBBLESTONE.defaultBlockState()
        );

        TestWorld netherWorld = new TestWorld();
        netherWorld.setBlockState(freePathPos, Blocks.NETHERRACK.defaultBlockState());
        netherWorld.setBlockState(paidCobblePos, Blocks.NETHERRACK.defaultBlockState());

        PathBuildTask task = new PathBuildTask(PathBuildTask.builder(playerId)
                .positions(List.of(freePathPos, paidCobblePos))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .dimension(Level.OVERWORLD)
        ) {
            @Override
            protected ResourceKey<Level> resolveWorldDimension(LevelAccessor w) {
                return w == netherWorld ? Level.NETHER : Level.OVERWORLD;
            }
        };

        Map<BlockPos, Item> perPosReqs = task.computeRequiredMaterialsByPosition(world);
        task.recordUpfrontDeductions(perPosReqs);
        assertThat(perPosReqs).doesNotContainKey(freePathPos);
        assertThat(perPosReqs).containsEntry(paidCobblePos, Items.COBBLESTONE);

        // Executing against Nether must be completely rejected
        int executedInNether = task.executeBatch(netherWorld, null, ItemStack.EMPTY, 10);
        assertThat(executedInNether).isEqualTo(0);
        assertThat(netherWorld.getBlockState(freePathPos)).isEqualTo(Blocks.NETHERRACK.defaultBlockState());
        assertThat(netherWorld.getBlockState(paidCobblePos)).isEqualTo(Blocks.NETHERRACK.defaultBlockState());
        assertThat(task.getRemainingPositions()).hasSize(2);

        // Refund evaluated even against Nether must ONLY return 1 cobblestone (zero dirt duped)
        Map<Item, Integer> refund = task.computeRemainingRefundMaterials(netherWorld);
        assertThat(refund).containsOnly(Map.entry(Items.COBBLESTONE, 1));
    }

    @Test
    @DisplayName("Creative PathBuildTask flushes partial recorded changes to undo history on cancel without duplicates")
    void testCreativeTaskCancelCommitsPartialHistoryOnce() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        BlockPos p3 = new BlockPos(2, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p2, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p3, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(
                p1, Blocks.STONE.defaultBlockState(),
                p2, Blocks.STONE.defaultBlockState(),
                p3, Blocks.STONE.defaultBlockState()
        );

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(p1, p2, p3))
                .targetStates(targets)
                .creative(true)
                .build();
        task.executeBatch(world, null, null, 2);

        CreativePathHistoryManager history = CreativePathHistoryManager.getInstance();
        assertThat(task.isComplete()).isFalse();
        assertThat(history.canUndo(playerId)).isFalse();

        task.cancel();
        assertThat(history.canUndo(playerId)).isTrue();
        assertThat(history.getUndoCount(playerId)).isEqualTo(1);

        // Calling cancel again must not duplicate the history entry
        task.cancel();
        assertThat(history.getUndoCount(playerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Overriding an active creative task in PathBuildQueue preserves its placed blocks in undo history")
    void testCreativeTaskOverrideViaQueueCommitsPartialHistory() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        BlockPos p3 = new BlockPos(2, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p2, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p3, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets1 = Map.of(
                p1, Blocks.COBBLESTONE.defaultBlockState(),
                p2, Blocks.COBBLESTONE.defaultBlockState(),
                p3, Blocks.COBBLESTONE.defaultBlockState()
        );
        PathBuildTask task1 = PathBuildTask.builder(playerId)
                .positions(List.of(p1, p2, p3))
                .targetStates(targets1)
                .creative(true)
                .build();
        PathBuildQueue.getInstance().queueTask(task1);
        PathBuildQueue.getInstance().tick(world, id -> null, id -> ItemStack.EMPTY, 1);

        CreativePathHistoryManager history = CreativePathHistoryManager.getInstance();
        assertThat(history.getUndoCount(playerId)).isEqualTo(0);

        PathBuildTask task2 = PathBuildTask.builder(playerId)
                .positions(List.of(new BlockPos(10, 64, 0)))
                .targetStates(Map.of(new BlockPos(10, 64, 0), Blocks.GRAVEL.defaultBlockState()))
                .creative(true)
                .build();
        PathBuildQueue.getInstance().queueTask(task2);

        assertThat(task1.isCancelled()).isTrue();
        assertThat(history.canUndo(playerId)).isTrue();
        assertThat(history.getUndoCount(playerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("TOCTOU safety skips and refunds ground changed to chest or ore between confirm and tick")
    void testToctouGroundChangedToProtectedSkipsAndRefunds() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p2, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(
                p1, Blocks.COBBLESTONE.defaultBlockState(),
                p2, Blocks.COBBLESTONE.defaultBlockState()
        );
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(p1, p2))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        SimpleContainer inv = new SimpleContainer(36);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        Map<BlockPos, Item> perPos = task.computeRequiredMaterialsByPosition(world);
        assertThat(InventoryValidator.deductBatch(inv, task.getRequiredMaterials(world))).isTrue();
        task.recordUpfrontDeductions(perPos);
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(3);

        // Mutate world AFTER confirmation: p1 becomes a chest, p2 becomes diamond ore
        world.setBlockState(p1, Blocks.CHEST.defaultBlockState());
        world.setBlockState(p2, Blocks.DIAMOND_ORE.defaultBlockState());

        int placed = task.executeBatch(world, inv, ItemStack.EMPTY, 10);
        assertThat(placed).isEqualTo(0);
        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(p1)).isEqualTo(Blocks.CHEST.defaultBlockState());
        assertThat(world.getBlockState(p2)).isEqualTo(Blocks.DIAMOND_ORE.defaultBlockState());
        // Both upfront cobblestones refunded cleanly (3 + 2 = 5)
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(5);
    }

    @Test
    @DisplayName("TOCTOU foliage re-check refuses to destroy chest placed where grass used to be")
    void testToctouFoliageChangedToChestIsPreserved() {
        BlockPos ground = new BlockPos(5, 64, 5);
        BlockPos overhead = ground.above();
        world.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(overhead, Blocks.SHORT_GRASS.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(Map.of(ground, Blocks.COBBLESTONE.defaultBlockState()))
                .foliage(Map.of(ground, List.of(overhead)))
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();

        // Before execution, player replaces grass with a chest!
        world.setBlockState(overhead, Blocks.CHEST.defaultBlockState());

        task.executeBatch(world, null, ItemStack.EMPTY, 10);
        assertThat(world.getBlockState(overhead)).isEqualTo(Blocks.CHEST.defaultBlockState());
        assertThat(world.getBlockState(ground)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
    }

    @Test
    @DisplayName("Last-block tool breakage places final planned block cleanly instead of aborting early")
    void testLastBlockToolBreakageStillPlacesFinalBlock() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        world.setBlockState(p1, Blocks.GRASS_BLOCK.defaultBlockState());

        SimpleContainer inv = new SimpleContainer(36);
        ItemStack almostBrokenShovel = new ItemStack(Items.WOODEN_SHOVEL);
        almostBrokenShovel.set(DataComponents.MAX_DAMAGE, 59);
        almostBrokenShovel.set(DataComponents.DAMAGE, 58); // Exactly 1 durability left!
        inv.setItem(0, almostBrokenShovel);

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(p1))
                .targetStates(Map.of(p1, Blocks.DIRT_PATH.defaultBlockState()))
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();

        int placed = task.executeBatch(world, inv, almostBrokenShovel, 10);
        assertThat(placed).isEqualTo(1);
        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(p1)).isEqualTo(Blocks.DIRT_PATH.defaultBlockState());
        assertThat(ToolRequirementResolver.getRemainingDurability(almostBrokenShovel)).isEqualTo(0);
    }

    @Test
    @DisplayName("Creative task clearing DoublePlantBlock records BOTH halves before destruction")
    void testCreativeDoublePlantSnapshotCapturesBothHalves() {
        BlockPos ground = new BlockPos(12, 64, 12);
        BlockPos lower = ground.above(1);
        BlockPos upper = ground.above(2);

        world.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(lower, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(upper, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(Map.of(ground, Blocks.COBBLESTONE.defaultBlockState()))
                .foliage(Map.of(ground, List.of(lower, upper)))
                .creative(true)
                .build();
        task.executeBatch(world, null, null, 10);

        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(lower).isAir()).isTrue();
        assertThat(world.getBlockState(upper).isAir()).isTrue();
        assertThat(CreativePathHistoryManager.getInstance().getUndoCount(playerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Survival task skips disallowed fluid target blocks without placing them")
    void testDisallowedSurvivalFluidTargetSkipped() {
        BlockPos ground = new BlockPos(15, 64, 15);
        world.setBlockState(ground, Blocks.DIRT.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(Map.of(ground, Blocks.WATER.defaultBlockState()))
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        int placed = task.executeBatch(world, null, ItemStack.EMPTY, 10);
        assertThat(placed).isEqualTo(0);
        assertThat(world.getBlockState(ground)).isEqualTo(Blocks.DIRT.defaultBlockState());
    }

    @Test
    @DisplayName("DoublePlantBlock partner discovery does not throw ConcurrentModificationException when only lower half was planned")
    void testDoublePlantPartnerDiscoveryNoCme() {
        BlockPos ground = new BlockPos(25, 64, 25);
        BlockPos lower = ground.above(1);
        BlockPos upper = ground.above(2);

        world.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(lower, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(upper, Blocks.TALL_GRASS.defaultBlockState()
                .setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));

        // Intentionally pass ONLY lower half in planned foliage to trigger dynamic partner discovery
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(Map.of(ground, Blocks.COBBLESTONE.defaultBlockState()))
                .foliage(Map.of(ground, List.of(lower)))
                .creative(true)
                .build();
        task.executeBatch(world, null, null, 10);

        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(lower).isAir()).isTrue();
        assertThat(world.getBlockState(upper).isAir()).isTrue();
    }

    @Test
    @DisplayName("Progressive Survival deduction consumes exactly 1 item per placed block and requires no refund on cancel")
    void testProgressiveDeductionPerPlacedBlockAndCleanCancel() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        BlockPos p3 = new BlockPos(2, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p2, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p3, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        targets.put(p1, Blocks.COBBLESTONE.defaultBlockState());
        targets.put(p2, Blocks.COBBLESTONE.defaultBlockState());
        targets.put(p3, Blocks.COBBLESTONE.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(p1, p2, p3))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        task.enableProgressiveMaterialDeduction();

        SimpleContainer inv = new SimpleContainer(36);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        assertThat(task.isProgressiveMaterialDeduction()).isTrue();
        assertThat(task.hasUpfrontDeductions()).isFalse();
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(5);

        assertThat(task.executeBatch(world, inv, ItemStack.EMPTY, 1)).isEqualTo(1);
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(4);
        assertThat(world.getBlockState(p1)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(p2)).isEqualTo(Blocks.DIRT.defaultBlockState());

        assertThat(task.executeBatch(world, inv, ItemStack.EMPTY, 1)).isEqualTo(1);
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(3);
        assertThat(world.getBlockState(p2)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(p3)).isEqualTo(Blocks.DIRT.defaultBlockState());

        // Cancelling mid-build leaves unconsumed materials untouched with 0 refund needed
        assertThat(task.computeRemainingRefundMaterials(world)).isEmpty();
        task.cancel();
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(3);
    }

    @Test
    @DisplayName("Progressive mode builds available materials first, pauses cleanly on missing item, and auto-resumes on restock")
    void testProgressiveSmartSelectionPauseAndAutoResume() {
        BlockPos cobblePos1 = new BlockPos(0, 64, 0);
        BlockPos gravelPos = new BlockPos(1, 64, 0);
        BlockPos cobblePos2 = new BlockPos(2, 64, 0);
        world.setBlockState(cobblePos1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(gravelPos, Blocks.DIRT.defaultBlockState());
        world.setBlockState(cobblePos2, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        targets.put(cobblePos1, Blocks.COBBLESTONE.defaultBlockState());
        targets.put(gravelPos, Blocks.GRAVEL.defaultBlockState());
        targets.put(cobblePos2, Blocks.COBBLESTONE.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(cobblePos1, gravelPos, cobblePos2))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        task.enableProgressiveMaterialDeduction();

        // Player has Gravel but temporarily dropped all Cobblestone
        SimpleContainer inv = new SimpleContainer(36);
        inv.setItem(0, new ItemStack(Items.GRAVEL, 1));

        // 1. Smart selection skips missing cobblestone and builds the available gravel block
        int placed1 = task.executeBatch(world, inv, ItemStack.EMPTY, 1);
        assertThat(placed1).isEqualTo(1);
        assertThat(world.getBlockState(gravelPos)).isEqualTo(Blocks.GRAVEL.defaultBlockState());
        assertThat(InventoryValidator.countItem(inv, Items.GRAVEL)).isEqualTo(0);
        assertThat(task.getPausedMissingItem()).isNull();

        // 2. Remaining blocks only need cobblestone -> pauses cleanly without cancelling
        int placed2 = task.executeBatch(world, inv, ItemStack.EMPTY, 1);
        assertThat(placed2).isEqualTo(0);
        assertThat(task.isCancelled()).isFalse();
        assertThat(task.isComplete()).isFalse();
        assertThat(task.getPausedMissingItem()).isEqualTo(Items.COBBLESTONE);
        assertThat(task.getRemainingPositions()).containsExactlyInAnyOrder(cobblePos1, cobblePos2);

        // 3. Player restocks 2 cobblestone -> task auto-resumes, clears pause state, and completes
        inv.setItem(1, new ItemStack(Items.COBBLESTONE, 2));
        int placed3 = task.executeBatch(world, inv, ItemStack.EMPTY, 10);
        assertThat(placed3).isEqualTo(2);
        assertThat(task.getPausedMissingItem()).isNull();
        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(cobblePos1)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(cobblePos2)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(0);
    }

    @Test
    @DisplayName("Progressive mode skips TOCTOU-protected positions with zero material deduction")
    void testProgressiveToctouProtectedSkipCostsZeroMaterials() {
        BlockPos chestPos = new BlockPos(0, 64, 0);
        BlockPos buildPos = new BlockPos(1, 64, 0);
        world.setBlockState(chestPos, Blocks.CHEST.defaultBlockState());
        world.setBlockState(buildPos, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(
                chestPos, Blocks.COBBLESTONE.defaultBlockState(),
                buildPos, Blocks.COBBLESTONE.defaultBlockState()
        );

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(chestPos, buildPos))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        task.enableProgressiveMaterialDeduction();

        SimpleContainer inv = new SimpleContainer(36);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        int placed = task.executeBatch(world, inv, ItemStack.EMPTY, 10);
        assertThat(placed).isEqualTo(1);
        assertThat(task.isComplete()).isTrue();
        assertThat(task.getSkippedCount()).isEqualTo(1);
        assertThat(world.getBlockState(chestPos)).isEqualTo(Blocks.CHEST.defaultBlockState());
        assertThat(world.getBlockState(buildPos)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        // Only 1 cobblestone deducted for buildPos; skipped chest cost 0
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(4);
    }

    @Test
    @DisplayName("BUG-10 regression: Creative path build clears and snapshots overhead flora BEFORE mutating ground block")
    void testCreativeFoliageClearedBeforeGroundMutationPreventsNeighborPop() {
        BlockPos ground = new BlockPos(30, 64, 30);
        BlockPos flora = ground.above();

        List<BlockPos> mutationOrder = new ArrayList<>();
        AtomicBoolean poppedByNeighborUpdate = new AtomicBoolean(false);

        TestWorld neighborSimWorld = new TestWorld() {
            @Override
            public boolean destroyBlock(BlockPos pos, boolean drop, Entity breakingEntity, int maxUpdateDepth) {
                mutationOrder.add(pos.immutable());
                return super.destroyBlock(pos, drop, breakingEntity, maxUpdateDepth);
            }

            @Override
            public boolean setBlock(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
                mutationOrder.add(pos.immutable());
                boolean result = super.setBlock(pos, state, flags, maxUpdateDepth);
                // Simulate vanilla neighbor update popping surface flora when grass becomes dirt_path
                if (pos.equals(ground) && state.is(Blocks.DIRT_PATH) && getBlockState(flora).is(Blocks.FERN)) {
                    super.setBlock(flora, Blocks.AIR.defaultBlockState(), flags, maxUpdateDepth);
                    poppedByNeighborUpdate.set(true);
                }
                return result;
            }
        };

        neighborSimWorld.setBlockState(ground, Blocks.GRASS_BLOCK.defaultBlockState());
        neighborSimWorld.setBlockState(flora, Blocks.FERN.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(ground))
                .targetStates(Map.of(ground, Blocks.DIRT_PATH.defaultBlockState()))
                .foliage(Map.of(ground, List.of(flora)))
                .creative(true)
                .build();
        task.executeBatch(neighborSimWorld, null, null, 10);

        assertThat(task.isComplete()).isTrue();
        assertThat(poppedByNeighborUpdate.get())
                .as("Overhead flora must be cleared before ground mutates into dirt_path")
                .isFalse();
        assertThat(mutationOrder).containsExactly(flora, ground);

        // Verify Creative undo history captured BOTH the grass ground and the overhead Fern
        CreativePathHistoryManager history = CreativePathHistoryManager.getInstance();
        assertThat(history.getUndoCount(playerId)).isEqualTo(1);
        try {
            Field field = CreativePathHistoryManager.class.getDeclaredField("undoStacks");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<UUID, Deque<PathChangeSet>> stacks =
                    (Map<UUID, Deque<PathChangeSet>>) field.get(history);
            PathChangeSet changeSet = stacks.get(playerId).peek();
            assertThat(changeSet).isNotNull();
            assertThat(changeSet.changes())
                    .extracting(BlockChangeSnapshot::pos,
                            BlockChangeSnapshot::beforeState)
                    .containsExactlyInAnyOrder(
                            Tuple.tuple(ground, Blocks.GRASS_BLOCK.defaultBlockState()),
                            Tuple.tuple(flora, Blocks.FERN.defaultBlockState())
                    );
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to inspect undoStacks", e);
        }
    }

    @Test
    @DisplayName("Missing tool pauses task without cancelling, still builds blocks with available tools, and auto-resumes when tool is restored")
    void testMissingToolPausesBuildsAvailableTerrainAndAutoResumes() {
        BlockPos stonePos = new BlockPos(0, 64, 0);
        BlockPos grassPos = new BlockPos(1, 64, 0);
        world.setBlockState(stonePos, Blocks.STONE.defaultBlockState());
        world.setBlockState(grassPos, Blocks.GRASS_BLOCK.defaultBlockState());

        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        targets.put(stonePos, Blocks.COBBLESTONE.defaultBlockState());
        targets.put(grassPos, Blocks.COBBLESTONE.defaultBlockState());

        PathBuildTask task = new PathBuildTask(PathBuildTask.builder(playerId)
                .positions(List.of(stonePos, grassPos))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
        ) {
            @Override
            protected boolean isToolCheckEnforced(ServerPlayer serverPlayer) {
                return true;
            }
        };
        task.enableProgressiveMaterialDeduction();

        SimpleContainer inv = new SimpleContainer(36);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        ItemStack shovel = new ItemStack(Items.NETHERITE_SHOVEL);
        shovel.set(DataComponents.MAX_DAMAGE, 2031);
        shovel.set(DataComponents.DAMAGE, 0);
        inv.setItem(1, shovel);
        // Intentionally NO pickaxe in inventory!

        // 1. Smart selection skips stonePos (missing pickaxe) and places grassPos using shovel, then pauses for pickaxes
        int placed1 = task.executeBatch(world, inv, ItemStack.EMPTY, 10);
        assertThat(placed1).isEqualTo(1);
        assertThat(world.getBlockState(grassPos)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(world.getBlockState(stonePos)).isEqualTo(Blocks.STONE.defaultBlockState());
        assertThat(task.isCancelled()).isFalse();
        assertThat(task.isComplete()).isFalse();
        assertThat(task.getPausedMissingToolType()).isEqualTo("pickaxes");
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(4); // zero material leaked for paused stonePos

        // 2. Player picks up a pickaxe -> task auto-resumes, clears pause state, and finishes stonePos
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        pickaxe.set(DataComponents.MAX_DAMAGE, 250);
        pickaxe.set(DataComponents.DAMAGE, 0);
        inv.setItem(2, pickaxe);

        int placed2 = task.executeBatch(world, inv, ItemStack.EMPTY, 10);
        assertThat(placed2).isEqualTo(1);
        assertThat(task.getPausedMissingToolType()).isNull();
        assertThat(task.isComplete()).isTrue();
        assertThat(world.getBlockState(stonePos)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        assertThat(InventoryValidator.countItem(inv, Items.COBBLESTONE)).isEqualTo(3);
    }
}
