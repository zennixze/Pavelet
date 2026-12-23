package com.pavelet.economy;

import net.minecraft.SharedConstants;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryValidatorTest {

    @BeforeAll
    static void setUp() {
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

    @Test
    @DisplayName("validateBatch returns passed=true in creative mode with 0 required items")
    void testValidateBatchCreative() {
        SimpleContainer inventory = new SimpleContainer(36);
        List<BlockState> planned = List.of(
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState(),
                Blocks.DIRT.defaultBlockState()
        );

        InventoryValidator.ValidationResult result = InventoryValidator.validateBatch(inventory, planned, true);

        assertThat(result.passed()).isTrue();
        assertThat(result.requirements()).isEmpty();
        assertThat(result.totalBlocks()).isEqualTo(3);
    }

    @Test
    @DisplayName("validateBatch returns passed=true when survival inventory has sufficient items")
    void testValidateBatchSufficientSurvival() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(1, new ItemStack(Items.GRAVEL, 32));

        List<BlockState> planned = List.of(
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState()
        );

        InventoryValidator.ValidationResult result = InventoryValidator.validateBatch(inventory, planned, false);

        assertThat(result.passed()).isTrue();
        assertThat(result.totalBlocks()).isEqualTo(3);

        InventoryValidator.MaterialRequirement cobbleReq = result.requirements().get(Items.COBBLESTONE);
        assertThat(cobbleReq).isNotNull();
        assertThat(cobbleReq.requiredCount()).isEqualTo(2);
        assertThat(cobbleReq.availableCount()).isEqualTo(64);
        assertThat(cobbleReq.missingCount()).isEqualTo(0);
        assertThat(cobbleReq.isSufficient()).isTrue();

        InventoryValidator.MaterialRequirement gravelReq = result.requirements().get(Items.GRAVEL);
        assertThat(gravelReq).isNotNull();
        assertThat(gravelReq.requiredCount()).isEqualTo(1);
        assertThat(gravelReq.availableCount()).isEqualTo(32);
        assertThat(gravelReq.missingCount()).isEqualTo(0);
        assertThat(gravelReq.isSufficient()).isTrue();
    }

    @Test
    @DisplayName("validateBatch returns passed=false and correct missing counts when items are lacking")
    void testValidateBatchInsufficientSurvival() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 2));

        List<BlockState> planned = List.of(
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState()
        );

        InventoryValidator.ValidationResult result = InventoryValidator.validateBatch(inventory, planned, false);

        assertThat(result.passed()).isFalse();
        assertThat(result.totalBlocks()).isEqualTo(5);
        assertThat(result.totalMissingItems()).isEqualTo(3);

        InventoryValidator.MaterialRequirement cobbleReq = result.requirements().get(Items.COBBLESTONE);
        assertThat(cobbleReq).isNotNull();
        assertThat(cobbleReq.requiredCount()).isEqualTo(4);
        assertThat(cobbleReq.availableCount()).isEqualTo(2);
        assertThat(cobbleReq.missingCount()).isEqualTo(2);
        assertThat(cobbleReq.isSufficient()).isFalse();

        InventoryValidator.MaterialRequirement gravelReq = result.requirements().get(Items.GRAVEL);
        assertThat(gravelReq).isNotNull();
        assertThat(gravelReq.requiredCount()).isEqualTo(1);
        assertThat(gravelReq.availableCount()).isEqualTo(0);
        assertThat(gravelReq.missingCount()).isEqualTo(1);
        assertThat(gravelReq.isSufficient()).isFalse();
    }

    @Test
    @DisplayName("countItem correctly sums matching item counts across standard slots")
    void testCountItemStandard() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.DIRT, 64));
        inventory.setItem(3, new ItemStack(Items.DIRT, 10));
        inventory.setItem(5, new ItemStack(Items.COBBLESTONE, 32));

        assertThat(InventoryValidator.countItem(inventory, Items.DIRT)).isEqualTo(74);
        assertThat(InventoryValidator.countItem(inventory, Items.COBBLESTONE)).isEqualTo(32);
        assertThat(InventoryValidator.countItem(inventory, Items.SAND)).isEqualTo(0);
    }

    @Test
    @DisplayName("deductMaterial shrinks items across multiple stacks and removes empty stacks")
    void testDeductMaterialMultipleStacks() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.DIRT, 5));
        inventory.setItem(1, new ItemStack(Items.DIRT, 10));

        boolean success = InventoryValidator.deductMaterial(inventory, Items.DIRT, 8);

        assertThat(success).isTrue();
        assertThat(inventory.getItem(0).isEmpty()).isTrue();
        assertThat(inventory.getItem(1).getCount()).isEqualTo(7);
        assertThat(InventoryValidator.countItem(inventory, Items.DIRT)).isEqualTo(7);
    }

    @Test
    @DisplayName("deductMaterial fails and modifies nothing when total items are insufficient")
    void testDeductMaterialInsufficient() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.DIRT, 5));

        boolean success = InventoryValidator.deductMaterial(inventory, Items.DIRT, 10);

        assertThat(success).isFalse();
        assertThat(inventory.getItem(0).getCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("deductBatch atomic transaction: fails completely if ANY item is insufficient")
    void testDeductBatchAtomicFailure() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        inventory.setItem(1, new ItemStack(Items.GRAVEL, 2));

        Map<Item, Integer> toDeduct = Map.of(
                Items.COBBLESTONE, 5,
                Items.GRAVEL, 5
        );

        boolean success = InventoryValidator.deductBatch(inventory, toDeduct);

        assertThat(success).isFalse();
        // Cobblestone must NOT have been deducted since gravel was insufficient
        assertThat(inventory.getItem(0).getCount()).isEqualTo(10);
        assertThat(inventory.getItem(1).getCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("deductBatch deducts all items when all are sufficient")
    void testDeductBatchSuccess() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        inventory.setItem(1, new ItemStack(Items.GRAVEL, 10));

        Map<Item, Integer> toDeduct = Map.of(
                Items.COBBLESTONE, 4,
                Items.GRAVEL, 6
        );

        boolean success = InventoryValidator.deductBatch(inventory, toDeduct);

        assertThat(success).isTrue();
        assertThat(inventory.getItem(0).getCount()).isEqualTo(6);
    }

    @Test
    @DisplayName("countItem deep scans inside Shulker Boxes and nested containers")
    void testCountItemWithShulkerBox() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.DIRT, 10));

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        net.minecraft.world.item.component.ItemContainerContents shulkerContents =
                net.minecraft.world.item.component.ItemContainerContents.fromItems(
                        List.of(new ItemStack(Items.DIRT, 32), new ItemStack(Items.COBBLESTONE, 64))
                );
        shulker.set(DataComponents.CONTAINER, shulkerContents);
        inventory.setItem(1, shulker);

        int totalDirt = InventoryValidator.countItem(inventory, Items.DIRT);
        int totalCobble = InventoryValidator.countItem(inventory, Items.COBBLESTONE);

        assertThat(totalDirt).isEqualTo(42);
        assertThat(totalCobble).isEqualTo(64);
    }

    @Test
    @DisplayName("getRequiredItem returns AIR when flattening existing grass block or dirt into dirt path")
    void testGetRequiredItemForDirtPathConversion() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        BlockState dirtPath = Blocks.DIRT_PATH.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();

        assertThat(InventoryValidator.getRequiredItem(grass, dirtPath)).isEqualTo(Items.AIR);
        assertThat(InventoryValidator.getRequiredItem(dirt, dirtPath)).isEqualTo(Items.AIR);
        assertThat(InventoryValidator.getRequiredItem(dirtPath, dirtPath)).isEqualTo(Items.AIR);

        // When placing on non-convertible block like Stone, it returns 1 Dirt item
        assertThat(InventoryValidator.getRequiredItem(stone, dirtPath)).isEqualTo(Items.DIRT);
    }

    @Test
    @DisplayName("isConvertibleToDirtPath correctly validates soil types")
    void testIsConvertibleToDirtPath() {
        assertThat(InventoryValidator.isConvertibleToDirtPath(Blocks.GRASS_BLOCK.defaultBlockState())).isTrue();
        assertThat(InventoryValidator.isConvertibleToDirtPath(Blocks.DIRT.defaultBlockState())).isTrue();
        assertThat(InventoryValidator.isConvertibleToDirtPath(Blocks.COARSE_DIRT.defaultBlockState())).isTrue();
        assertThat(InventoryValidator.isConvertibleToDirtPath(Blocks.STONE.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isConvertibleToDirtPath(null)).isFalse();
    }

    @Test
    @DisplayName("Survival target validation rejects fluids, fire, and non-item blocks while allowing dirt_path")
    void testSurvivalPlaceableTargetBlocksFluidsAndNonItems() {
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.WATER.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.LAVA.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.FIRE.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.SOUL_FIRE.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.BUBBLE_COLUMN.defaultBlockState())).isFalse();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.LIGHT.defaultBlockState())).isFalse();

        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.DIRT_PATH.defaultBlockState())).isTrue();
        assertThat(InventoryValidator.isSurvivalPlaceableTarget(Blocks.COBBLESTONE.defaultBlockState())).isTrue();

        var p1 = new net.minecraft.core.BlockPos(0, 64, 0);
        var p2 = new net.minecraft.core.BlockPos(1, 64, 0);
        var p3 = new net.minecraft.core.BlockPos(2, 64, 0);
        List<net.minecraft.core.BlockPos> positions = List.of(p1, p2, p3);
        Map<net.minecraft.core.BlockPos, BlockState> targets = Map.of(
                p1, Blocks.COBBLESTONE.defaultBlockState(),
                p2, Blocks.WATER.defaultBlockState(),
                p3, Blocks.FIRE.defaultBlockState()
        );
        assertThat(InventoryValidator.findDisallowedSurvivalBlocks(null, positions, targets))
                .containsExactlyInAnyOrder(
                        BuiltInRegistries.BLOCK.getKey(Blocks.WATER),
                        BuiltInRegistries.BLOCK.getKey(Blocks.FIRE)
                );

        SimpleContainer inv = new SimpleContainer(9);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        InventoryValidator.ValidationResult result = InventoryValidator.validateBatch(null, inv, positions, targets, false);
        assertThat(result.passed()).isFalse();
    }

    @Test
    @DisplayName("validateBatch with escrowCredits accounts for pending Path 1 refund before override")
    void testValidateBatchWithEscrowCredits() {
        SimpleContainer inv = new SimpleContainer(9);
        inv.setItem(0, new ItemStack(Items.COBBLESTONE, 5));

        List<net.minecraft.core.BlockPos> positions = new java.util.ArrayList<>();
        Map<net.minecraft.core.BlockPos, BlockState> targets = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 8; i++) {
            var pos = new net.minecraft.core.BlockPos(i, 64, 0);
            positions.add(pos);
            targets.put(pos, Blocks.COBBLESTONE.defaultBlockState());
        } // needs 8

        // Without escrow -> fails (5 < 8)
        assertThat(InventoryValidator.validateBatch(null, inv, positions, targets, false).passed()).isFalse();

        // With 3 escrow credits from Path 1 -> passes (5 + 3 >= 8)
        InventoryValidator.ValidationResult withEnoughEscrow =
                InventoryValidator.validateBatch(null, inv, positions, targets, false, Map.of(Items.COBBLESTONE, 3));
        assertThat(withEnoughEscrow.passed()).isTrue();
        assertThat(withEnoughEscrow.requirements().get(Items.COBBLESTONE).availableCount()).isEqualTo(8);

        // With only 2 escrow credits -> still fails (5 + 2 < 8)
        InventoryValidator.ValidationResult withShortEscrow =
                InventoryValidator.validateBatch(null, inv, positions, targets, false, Map.of(Items.COBBLESTONE, 2));
        assertThat(withShortEscrow.passed()).isFalse();
        assertThat(withShortEscrow.requirements().get(Items.COBBLESTONE).missingCount()).isEqualTo(1);
    }
}
