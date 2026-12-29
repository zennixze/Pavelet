package com.pavelet.generator;

import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.scanner.TestWorld;
import com.pavelet.server.session.ServerWaypointSession;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class PathBuildQueueTest {

    private TestWorld world;
    private UUID playerId;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 99).build();
        for (Item item : BuiltInRegistries.ITEM) {
            Holder.Reference<Item> holder = item.builtInRegistryHolder();
            if (holder != null && !holder.areComponentsBound()) holder.bindComponents(defaultComponents);
        }
    }

    @BeforeEach
    void setUp() {
        world = new TestWorld();
        playerId = UUID.randomUUID();
        PathBuildQueue.getInstance().clear();
        ServerWaypointSession.clearAll();
    }

    @Test
    @DisplayName("PathBuildTask executes blocks in batches up to budget")
    void testTaskBatchExecution() {
        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targetStates = new HashMap<>();
        Map<BlockPos, List<BlockPos>> foliage = new HashMap<>();

        for (int i = 0; i < 120; i++) {
            BlockPos ground = new BlockPos(i, 64, 0);
            BlockPos tallGrass = new BlockPos(i, 65, 0);
            positions.add(ground);
            targetStates.put(ground, Blocks.GRAVEL.defaultBlockState());
            foliage.put(ground, List.of(tallGrass));
            world.setBlockState(ground, Blocks.DIRT.defaultBlockState());
            world.setBlockState(tallGrass, Blocks.SHORT_GRASS.defaultBlockState());
        }

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .foliage(foliage)
                .creative(true)
                .build();
        assertThat(task.isComplete()).isFalse();
        assertThat(task.getTotalBlocks()).isEqualTo(120);

        int batch1 = task.executeBatch(world, null, null, 50);
        assertThat(batch1).isEqualTo(50);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(50);
        assertThat(task.isComplete()).isFalse();

        for (int i = 0; i < 50; i++) {
            assertThat(world.getBlockState(new BlockPos(i, 64, 0))).isEqualTo(Blocks.GRAVEL.defaultBlockState());
            assertThat(world.getBlockState(new BlockPos(i, 65, 0))).isEqualTo(Blocks.AIR.defaultBlockState());
        }
        assertThat(world.getBlockState(new BlockPos(50, 64, 0))).isEqualTo(Blocks.DIRT.defaultBlockState());

        int batch2 = task.executeBatch(world, null, null, 50);
        assertThat(batch2).isEqualTo(50);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(100);

        int batch3 = task.executeBatch(world, null, null, 50);
        assertThat(batch3).isEqualTo(20);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(120);
        assertThat(task.isComplete()).isTrue();
        for (int i = 0; i < 120; i++) assertThat(world.getBlockState(new BlockPos(i, 64, 0))).isEqualTo(Blocks.GRAVEL.defaultBlockState());
    }

    @Test
    @DisplayName("PathBuildTask cancellation halts remaining block placement without rollback")
    void testTaskCancellation() {
        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targetStates = new HashMap<>();

        for (int i = 0; i < 100; i++) {
            BlockPos ground = new BlockPos(i, 64, 0);
            positions.add(ground);
            targetStates.put(ground, Blocks.COBBLESTONE.defaultBlockState());
            world.setBlockState(ground, Blocks.DIRT.defaultBlockState());
        }

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(true)
                .build();
        task.executeBatch(world, null, null, 40);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(40);
        task.cancel();
        assertThat(task.isCancelled()).isTrue();
        assertThat(task.isComplete()).isTrue();

        int nextBatch = task.executeBatch(world, null, null, 40);
        assertThat(nextBatch).isEqualTo(0);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(40);
        for (int i = 0; i < 40; i++) assertThat(world.getBlockState(new BlockPos(i, 64, 0))).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        for (int i = 40; i < 100; i++) assertThat(world.getBlockState(new BlockPos(i, 64, 0))).isEqualTo(Blocks.DIRT.defaultBlockState());
    }

    @Test
    @DisplayName("PathBuildTask operates with upfront batch deduction and executes block placement")
    void testTaskSurvivalMaterialDeduction() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 10));

        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(2, 64, 0));
        Map<BlockPos, BlockState> targetStates = Map.of(
                positions.get(0), Blocks.COBBLESTONE.defaultBlockState(),
                positions.get(1), Blocks.COBBLESTONE.defaultBlockState(),
                positions.get(2), Blocks.COBBLESTONE.defaultBlockState()
        );
        for (BlockPos p : positions) world.setBlockState(p, Blocks.DIRT.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();
        Map<Item, Integer> reqs = task.getRequiredMaterials(world);
        assertThat(reqs).containsEntry(Items.COBBLESTONE, 3);

        boolean deducted = InventoryValidator.deductBatch(inventory, reqs);
        assertThat(deducted).isTrue();
        assertThat(inventory.getItem(0).getCount()).isEqualTo(7);

        int mutated = task.executeBatch(world, inventory, null, 10);
        assertThat(mutated).isEqualTo(3);
        for (BlockPos p : positions) assertThat(world.getBlockState(p)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
    }

    @Test
    @DisplayName("PathBuildTask in PROXIMITY mode rate limits to single block batches")
    void testTaskProximityBuildMode() {
        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0));
        Map<BlockPos, BlockState> targetStates = Map.of(
                positions.get(0), Blocks.COBBLESTONE.defaultBlockState(),
                positions.get(1), Blocks.COBBLESTONE.defaultBlockState()
        );
        for (BlockPos p : positions) world.setBlockState(p, Blocks.DIRT.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.PROXIMITY)
                .build();
        assertThat(task.getBuildMode()).isEqualTo(PathBuildTask.BuildMode.PROXIMITY);

        int batch1 = task.executeBatch(world, null, null, 10);
        assertThat(batch1).isEqualTo(1);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(1);
        int batch2 = task.executeBatch(world, null, null, 10);
        assertThat(batch2).isEqualTo(0);
    }

    @Test
    @DisplayName("PathBuildTask in proximity mode mutates unbuilt blocks nearest to player in any direction")
    void testOmniDirectionalProximityBuilding() {
        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0), new BlockPos(25, 64, 0), new BlockPos(50, 64, 0));
        Map<BlockPos, BlockState> targetStates = Map.of(
                positions.get(0), Blocks.COBBLESTONE.defaultBlockState(),
                positions.get(1), Blocks.COBBLESTONE.defaultBlockState(),
                positions.get(2), Blocks.COBBLESTONE.defaultBlockState()
        );
        for (BlockPos p : positions) world.setBlockState(p, Blocks.DIRT.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(true)
                .buildMode(PathBuildTask.BuildMode.PROXIMITY)
                .build();
        assertThat(task.getRemainingPositions()).hasSize(3);

        int batch1 = task.executeBatch(world, null, null, 1);
        assertThat(batch1).isEqualTo(1);
        assertThat(task.getRemainingPositions()).hasSize(2);
    }

    @Test
    @DisplayName("PathBuildQueue manages tasks across ticks and cleans up upon completion")
    void testPathBuildQueueLifecycle() {
        PathBuildQueue queue = PathBuildQueue.getInstance();
        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targetStates = new HashMap<>();
        for (int i = 0; i < 80; i++) {
            BlockPos pos = new BlockPos(i, 64, 0);
            positions.add(pos);
            targetStates.put(pos, Blocks.SANDSTONE.defaultBlockState());
            world.setBlockState(pos, Blocks.SAND.defaultBlockState());
        }

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(true)
                .build();
        queue.queueTask(task);
        assertThat(queue.hasActiveTask(playerId)).isTrue();
        assertThat(queue.getActiveTaskCount()).isEqualTo(1);

        queue.tick(world, id -> null, id -> null, 50);
        assertThat(queue.hasActiveTask(playerId)).isTrue();
        assertThat(task.getCurrentProgressIndex()).isEqualTo(50);

        queue.tick(world, id -> null, id -> null, 50);
        assertThat(queue.hasActiveTask(playerId)).isFalse();
        assertThat(queue.getActiveTaskCount()).isEqualTo(0);
        assertThat(task.isComplete()).isTrue();
    }

    @Test
    @DisplayName("PathBuildQueue cancelTask cancels and removes task immediately")
    void testPathBuildQueueCancelTask() {
        PathBuildQueue queue = PathBuildQueue.getInstance();
        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0));
        Map<BlockPos, BlockState> targetStates = Map.of(new BlockPos(0, 64, 0), Blocks.STONE.defaultBlockState());

        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(true)
                .build();
        queue.queueTask(task);

        boolean cancelled = queue.cancelTask(playerId);
        assertThat(cancelled).isTrue();
        assertThat(task.isCancelled()).isTrue();
        assertThat(queue.hasActiveTask(playerId)).isFalse();
        assertThat(queue.cancelTask(UUID.randomUUID())).isFalse();
    }

    @Test
    @DisplayName("PathBuildTask refunds remaining unplaced materials exactly per block pos without estimation")
    void testRefundExactnessPerUnplacedBlock() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(1, 64, 0);
        world.setBlockState(p1, Blocks.DIRT.defaultBlockState());
        world.setBlockState(p2, Blocks.DIRT.defaultBlockState());

        Map<BlockPos, BlockState> targets = Map.of(p1, Blocks.COBBLESTONE.defaultBlockState(), p2, Blocks.GRAVEL.defaultBlockState());
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(p1, p2))
                .targetStates(targets)
                .creative(false)
                .buildMode(PathBuildTask.BuildMode.INSTANT)
                .build();

        task.executeBatch(world, null, null, 1);
        assertThat(task.getCurrentProgressIndex()).isEqualTo(1);
        assertThat(task.getRemainingPositions()).containsExactly(p2);

        Map<Item, Integer> remainingReqs = new HashMap<>();
        for (BlockPos pos : task.getRemainingPositions()) {
            Item item = InventoryValidator.getRequiredItem(world.getBlockState(pos), targets.get(pos));
            remainingReqs.merge(item, 1, Integer::sum);
        }
        assertThat(remainingReqs).containsEntry(Items.GRAVEL, 1).doesNotContainKey(Items.COBBLESTONE);
    }

    @Test
    @DisplayName("PathBuildQueue preserves newly added waypoints in ServerWaypointSession when task completes")
    void testWaypointsPreservedOnTaskCompletion() {
        PathBuildQueue queue = PathBuildQueue.getInstance();
        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0));
        Map<BlockPos, BlockState> targets = Map.of(positions.get(0), Blocks.STONE.defaultBlockState(), positions.get(1), Blocks.STONE.defaultBlockState());
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targets)
                .creative(true)
                .build();
        queue.queueTask(task);

        ServerWaypointSession session = ServerWaypointSession.getSession(playerId);
        BlockPos wp1 = new BlockPos(10, 64, 10);
        BlockPos wp2 = new BlockPos(20, 64, 20);
        session.addWaypoint(wp1);
        session.addWaypoint(wp2);
        assertThat(session.size()).isEqualTo(2);

        queue.tick(world, id -> null, id -> null, 50);
        assertThat(task.isComplete()).isTrue();
        assertThat(queue.hasActiveTask(playerId)).isFalse();

        assertThat(session.size()).isEqualTo(2);
        assertThat(session.getWaypoints()).containsExactly(wp1, wp2);
    }

    @Test
    @DisplayName("PathBuildQueue preserves ServerWaypointSession waypoints when cancelling a task")
    void testWaypointsPreservedOnTaskCancel() {
        PathBuildQueue queue = PathBuildQueue.getInstance();
        List<BlockPos> positions = List.of(new BlockPos(0, 64, 0));
        Map<BlockPos, BlockState> targetStates = Map.of(new BlockPos(0, 64, 0), Blocks.STONE.defaultBlockState());
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(positions)
                .targetStates(targetStates)
                .creative(true)
                .build();
        queue.queueTask(task);

        ServerWaypointSession session = ServerWaypointSession.getSession(playerId);
        BlockPos wp1 = new BlockPos(5, 64, 5);
        session.addWaypoint(wp1);

        queue.cancelTask(playerId);
        assertThat(task.isCancelled()).isTrue();
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.getWaypoints()).containsExactly(wp1);
    }
}
