package com.pavelet.client;

import com.pavelet.client.interaction.BlueprintAutoPickHandler;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class BlueprintAutoPickHandlerTest {

    private PathPreset testPreset;

    @BeforeAll
    static void setUpAll() {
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
        BlueprintAutoPickHandler.resetCooldown();

        testPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test_preset"),
                1,
                "Test Preset",
                "preset.pavelet.test",
                100L,
                2,
                0.1,
                0.0,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt"), 1.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 1.0, PlacementZone.EDGE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "stick"), 1.0, PlacementZone.CORE)
                )
        );
    }

    @Test
    @DisplayName("resetCooldown restores base cooldown and resets last switch timestamp")
    void testResetCooldown() {
        BlueprintAutoPickHandler.setLastSlotSwitchTime(123456789L);
        BlueprintAutoPickHandler.setCurrentCooldownMs(500L);

        BlueprintAutoPickHandler.resetCooldown();

        assertThat(BlueprintAutoPickHandler.getLastSlotSwitchTime()).isEqualTo(0L);
        assertThat(BlueprintAutoPickHandler.getCurrentCooldownMs()).isEqualTo(150L);
    }

    @Test
    @DisplayName("isCombatOrFoodItem identifies weapons, tools, shields, and food items")
    void testIsCombatOrFoodItem() {
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(null)).isFalse();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(ItemStack.EMPTY)).isFalse();

        // Weapons and combat gear
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.DIAMOND_SWORD))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.IRON_AXE))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.NETHERITE_PICKAXE))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.BOW))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.CROSSBOW))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.SHIELD))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.TRIDENT))).isTrue();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.MACE))).isTrue();

        // Building blocks and benign items should not be classified as combat/food
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.DIRT))).isFalse();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.COBBLESTONE))).isFalse();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.STICK))).isFalse();
        assertThat(BlueprintAutoPickHandler.isCombatOrFoodItem(new ItemStack(Items.FEATHER))).isFalse();
    }

    @Test
    @DisplayName("isEligibleBlueprintMaterial strictly matches palette items and dirt/shovel for dirt_path presets")
    void testIsEligibleBlueprintMaterial() {
        // Empty / null hand must NOT be hijacked
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(null, testPreset)).isFalse();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(ItemStack.EMPTY, testPreset)).isFalse();

        // Palette-matching block items and non-block items
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.DIRT), testPreset)).isTrue();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.COBBLESTONE), testPreset)).isTrue();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.STICK), testPreset)).isTrue();

        // Unrelated block items and non-block items NOT in palette must NOT be hijacked
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.STONE_BRICKS), testPreset)).isFalse();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.OAK_PLANKS), testPreset)).isFalse();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.FEATHER), testPreset)).isFalse();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.DIAMOND), testPreset)).isFalse();

        // Preset containing minecraft:dirt_path accepts dirt and shovels
        PathPreset dirtPathPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "dirt_path_only"),
                1, "Dirt Path Only", "preset.pavelet.dp", 1L, 2, 0.1, 0.0,
                "#pavelet:natural_terrains", Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true, true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.CORE))
        );
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.DIRT), dirtPathPreset)).isTrue();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.WOODEN_SHOVEL), dirtPathPreset)).isTrue();
        assertThat(BlueprintAutoPickHandler.isEligibleBlueprintMaterial(new ItemStack(Items.COBBLESTONE), dirtPathPreset)).isFalse();
    }

    @Test
    @DisplayName("shouldAutoPickRun strictly requires BLUEPRINT_MODE, locked stencil, enabled config, >=2 waypoints, and pavelet enabled")
    void testShouldAutoPickRunStrictlyLockedBlueprintOnly() {
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, true, 2, true)).isTrue();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, false, true, 2, true)).isFalse();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, false, 2, true)).isFalse();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(false, true, true, 2, true)).isFalse();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, true, 1, true)).isFalse();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, true, 2, false)).isFalse();
        // Pausing while sneaking ensures Shift+RMB stencil unlock never gets interrupted by Auto-Pick
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, true, 2, true, false)).isTrue();
        assertThat(BlueprintAutoPickHandler.shouldAutoPickRun(true, true, true, 2, true, true)).isFalse();
    }

    @Test
    @DisplayName("resolveHotbarSlotForTarget picks shovel on soil and dirt on stone for dirt_path targets")
    void testResolveHotbarSlotForTargetDirtPath() {
        net.minecraft.world.SimpleContainer inv = new net.minecraft.world.SimpleContainer(36);
        inv.setItem(1, new ItemStack(Items.IRON_SHOVEL));
        inv.setItem(3, new ItemStack(Items.DIRT, 32));
        inv.setItem(6, new ItemStack(Items.COBBLESTONE, 64));

        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var dirtPath = net.minecraft.world.level.block.Blocks.DIRT_PATH.defaultBlockState();
        var cobble = net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();

        // dirt_path over grass -> shovel (slot 1)
        assertThat(BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inv, grass, dirtPath)).isEqualTo(1);
        // dirt_path over stone -> dirt (slot 3)
        assertThat(BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inv, stone, dirtPath)).isEqualTo(3);
        // regular cobblestone -> cobblestone (slot 6)
        assertThat(BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inv, grass, cobble)).isEqualTo(6);

        // dirt_path over AIR when player carries direct dirt_path block (Creative) -> direct slot, else dirt fallback
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        assertThat(BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inv, air, dirtPath)).isEqualTo(3);
        inv.setItem(5, new ItemStack(Items.DIRT_PATH, 16));
        assertThat(BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inv, air, dirtPath)).isEqualTo(5);
    }

    @Test
    @DisplayName("resolvePlannedTargetPos resolves dug-out AIR placement holes via hitPos.relative(direction)")
    void testResolvePlannedTargetPosForAirHoleAndSolidGround() {
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        var cobble = net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();
        var gravel = net.minecraft.world.level.block.Blocks.GRAVEL.defaultBlockState();

        var holePos = new net.minecraft.core.BlockPos(5, 64, 0);
        var floorBelowHole = new net.minecraft.core.BlockPos(5, 63, 0);
        var neighborWall = new net.minecraft.core.BlockPos(4, 64, 0);

        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> planned =
                java.util.Map.of(holePos, cobble, neighborWall, gravel);
        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> world =
                new java.util.HashMap<>();
        world.put(floorBelowHole, dirt);
        world.put(holePos, air);
        world.put(neighborWall, grass);

        // 1. Aiming at the dirt floor underneath a broken AIR hole -> resolves to holePos (5, 64, 0)
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                planned, floorBelowHole, net.minecraft.core.Direction.UP, world::get))
                .isEqualTo(holePos);

        // 2. Aiming at the side wall facing into the broken AIR hole -> resolves to holePos (5, 64, 0)
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                planned, neighborWall, net.minecraft.core.Direction.EAST, world::get))
                .isEqualTo(holePos);

        // 3. Aiming at the TOP of intact unbuilt grass neighbor -> resolves to neighborWall (4, 64, 0)
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                planned, neighborWall, net.minecraft.core.Direction.UP, world::get))
                .isEqualTo(neighborWall);

        // 4. Once holePos is built with cobblestone -> returns null when aiming at floor below it
        world.put(holePos, cobble);
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                planned, floorBelowHole, net.minecraft.core.Direction.UP, world::get))
                .isNull();

        // 5. Aiming at replaceable short_grass at hitPos resolves hitPos directly (even if adjacent slot is an AIR hole)
        var grassPlantPos = new net.minecraft.core.BlockPos(6, 64, 0);
        var adjacentAirHole = new net.minecraft.core.BlockPos(7, 64, 0);
        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> replaceablePlanned =
                java.util.Map.of(grassPlantPos, cobble, adjacentAirHole, gravel);
        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> replaceableWorld =
                new java.util.HashMap<>();
        replaceableWorld.put(grassPlantPos, net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState());
        replaceableWorld.put(adjacentAirHole, air);
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                replaceablePlanned, grassPlantPos, net.minecraft.core.Direction.EAST, replaceableWorld::get))
                .isEqualTo(grassPlantPos);

        // 6. Aiming at a non-planned fence next to a SOLID unbuilt planned block returns null (does not hijack hotbar)
        var fencePos = new net.minecraft.core.BlockPos(3, 64, 0);
        world.put(fencePos, net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState());
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                planned, fencePos, net.minecraft.core.Direction.EAST, world::get))
                .isNull();

        // 7. Sideways rotated pillar matching target block type counts as built -> returns null
        var basaltPos = new net.minecraft.core.BlockPos(8, 64, 0);
        var defaultBasalt = net.minecraft.world.level.block.Blocks.BASALT.defaultBlockState();
        var sidewaysBasalt = defaultBasalt.setValue(
                net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
                net.minecraft.core.Direction.Axis.Z
        );
        assertThat(BlueprintAutoPickHandler.resolvePlannedTargetPos(
                java.util.Map.of(basaltPos, defaultBasalt),
                basaltPos.below(),
                net.minecraft.core.Direction.UP,
                pos -> pos.equals(basaltPos) ? sidewaysBasalt : dirt
        )).isNull();
    }

    @Test
    @DisplayName("findMatchingHotbarSlot finds items in hotbar (slots 0-8) and ignores main inventory (slots 9-35)")
    void testFindMatchingHotbarSlot() {
        net.minecraft.world.SimpleContainer inventory = new net.minecraft.world.SimpleContainer(36);

        // Null and air checks
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(null, Items.DIRT)).isEqualTo(-1);
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, null)).isEqualTo(-1);
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.AIR)).isEqualTo(-1);

        // Empty inventory
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.DIRT)).isEqualTo(-1);

        // Item placed in slot 0
        inventory.setItem(0, new ItemStack(Items.DIRT, 32));
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.DIRT)).isEqualTo(0);

        // Item placed in slot 5
        inventory.setItem(5, new ItemStack(Items.COBBLESTONE, 64));
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.COBBLESTONE)).isEqualTo(5);

        // Item placed in slot 8 (last hotbar slot)
        inventory.setItem(8, new ItemStack(Items.GRAVEL, 10));
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.GRAVEL)).isEqualTo(8);

        // Item placed in main inventory slot 9 (outside hotbar)
        inventory.setItem(9, new ItemStack(Items.OAK_PLANKS, 16));
        assertThat(BlueprintAutoPickHandler.findMatchingHotbarSlot(inventory, Items.OAK_PLANKS)).isEqualTo(-1);
    }

    @Test
    @DisplayName("onClientTick handles null client and disabled config safely")
    void testOnClientTickSafety() {
        boolean prev = PaveletConfig.getInstance().enableBlueprintAutoPick;
        try {
            assertDoesNotThrow(() -> BlueprintAutoPickHandler.onClientTick(null));

            PaveletConfig.getInstance().enableBlueprintAutoPick = false;
            assertDoesNotThrow(() -> BlueprintAutoPickHandler.onClientTick(null));
        } finally {
            PaveletConfig.getInstance().enableBlueprintAutoPick = prev;
        }
    }

    @Test
    @DisplayName("isVisualBlueprintOnly enforces visual mode on non-Pavelet servers and when server disables Survival auto-build")
    void testVisualBlueprintOnlyGate() {
        // Non-Pavelet server: always visual blueprint (even in Creative)
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(true, false, true)).isTrue();
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(true, true, true)).isTrue();

        // Pavelet server with allowSurvivalAutoBuild=true: full server mode
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(false, false, true)).isFalse();
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(false, true, true)).isFalse();

        // Pavelet server with allowSurvivalAutoBuild=false: Survival forced to visual blueprint, Creative still allowed
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(false, false, false)).isTrue();
        assertThat(com.pavelet.client.network.PaveletServerState.isVisualBlueprintOnly(false, true, false)).isFalse();
    }
}
