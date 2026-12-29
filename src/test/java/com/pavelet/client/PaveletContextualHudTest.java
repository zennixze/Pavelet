package com.pavelet.client;

import com.pavelet.client.hud.MaterialCostEstimator;
import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.economy.ToolRequirementResolver;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletContextualHudTest {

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
    @DisplayName("formatWaypointSummary shows ready when route is sufficient")
    void testFormatReady() {
        MaterialCostEstimator.CostSummary summary = new MaterialCostEstimator.CostSummary(
                50,
                Map.of(Items.DIRT, 50),
                Map.of(),
                Map.of("shovels", new ToolRequirementResolver.ToolDurabilitySummary("shovels", 50, 60, 1)),
                true
        );
        String text = PaveletContextualHud.formatWaypointSummary(summary).getString();
        assertThat(text).contains("✔ Route: 50 blocks (Ready)");
    }

    @Test
    @DisplayName("formatWaypointSummary shows missing items")
    void testFormatMissingItems() {
        MaterialCostEstimator.CostSummary summary = new MaterialCostEstimator.CostSummary(
                50,
                Map.of(Items.COBBLESTONE, 50),
                Map.of(Items.COBBLESTONE, 20),
                Map.of(),
                false
        );
        String text = PaveletContextualHud.formatWaypointSummary(summary).getString();
        assertThat(text).contains("✖ Need:").contains("x20");
    }

    @Test
    @DisplayName("formatWaypointSummary shows missing tool durability when items are sufficient")
    void testFormatMissingToolDurabilityOnly() {
        MaterialCostEstimator.CostSummary summary = new MaterialCostEstimator.CostSummary(
                50,
                Map.of(),
                Map.of(),
                Map.of("shovels", new ToolRequirementResolver.ToolDurabilitySummary("shovels", 50, 5, 1)),
                false
        );
        String text = PaveletContextualHud.formatWaypointSummary(summary).getString();
        assertThat(text).isEqualTo("✖ Need: Shovels 45 dur");
    }

    @Test
    @DisplayName("formatWaypointSummary shows both items and tool durability deficits")
    void testFormatBothDeficits() {
        MaterialCostEstimator.CostSummary summary = new MaterialCostEstimator.CostSummary(
                50,
                Map.of(Items.COBBLESTONE, 50),
                Map.of(Items.COBBLESTONE, 10),
                Map.of("pickaxes", new ToolRequirementResolver.ToolDurabilitySummary("pickaxes", 50, 20, 1)),
                false
        );
        String text = PaveletContextualHud.formatWaypointSummary(summary).getString();
        assertThat(text).contains("✖ Need:").contains("x10").contains("Pickaxes 30 dur");
    }

    @Test
    @DisplayName("formatProgressBar formats percentage and block counts correctly")
    void testFormatProgressBar() {
        String bar = PaveletContextualHud.formatProgressBar(25, 100).getString();
        assertThat(bar).contains("25%").contains("25/100 blocks").contains("Building:");

        String zeroBar = PaveletContextualHud.formatProgressBar(0, 50).getString();
        assertThat(zeroBar).contains("0%").contains("0/50 blocks");

        String fullBar = PaveletContextualHud.formatProgressBar(50, 50).getString();
        assertThat(fullBar).contains("100%").contains("50/50 blocks");
    }

    @Test
    @DisplayName("updateBuildProgress updates and clears build progress state")
    void testBuildProgressTracking() {
        PaveletContextualHud.reset();
        assertThat(PaveletContextualHud.isBuildInProgress()).isFalse();

        PaveletContextualHud.updateBuildProgress(10, 50, false, false);
        assertThat(PaveletContextualHud.isBuildInProgress()).isTrue();

        PaveletContextualHud.updateBuildProgress(50, 50, true, false);
        assertThat(PaveletContextualHud.isBuildInProgress()).isFalse();

        PaveletContextualHud.updateBuildProgress(10, 50, false, false);
        assertThat(PaveletContextualHud.isBuildInProgress()).isTrue();

        PaveletContextualHud.updateBuildProgress(10, 50, false, true);
        assertThat(PaveletContextualHud.isBuildInProgress()).isFalse();
    }

    @Test
    @DisplayName("formatHudTag clearly shows LOCKED Visual Only and Auto-Pick indicators only in Blueprint Mode")
    void testFormatHudTag() {
        assertThat(PaveletContextualHud.formatHudTag(false, false, true).getString()).isEqualTo("[Pavelet]");
        assertThat(PaveletContextualHud.formatHudTag(false, true, true).getString()).isEqualTo("[Pavelet]");
        assertThat(PaveletContextualHud.formatHudTag(true, false, true).getString()).isEqualTo("[Pavelet Blueprint]");
        assertThat(PaveletContextualHud.formatHudTag(true, true, false).getString())
                .contains("LOCKED").contains("Visual Only").doesNotContain("Auto-Pick");
        assertThat(PaveletContextualHud.formatHudTag(true, true, true).getString())
                .contains("LOCKED").contains("Auto-Pick");
    }

    @Test
    @DisplayName("formatTargetBlockHint shows zero-packet hotbar slot numbers, inventory fallback, and missing states")
    void testFormatTargetBlockHint() {
        net.minecraft.world.SimpleContainer inv = new net.minecraft.world.SimpleContainer(36);
        inv.setItem(0, new net.minecraft.world.item.ItemStack(Items.IRON_SHOVEL));
        inv.setItem(2, new net.minecraft.world.item.ItemStack(Items.COBBLESTONE, 32));
        inv.setItem(4, new net.minecraft.world.item.ItemStack(Items.DIRT, 16));
        inv.setItem(12, new net.minecraft.world.item.ItemStack(Items.GRAVEL, 16));

        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var cobble = net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState();
        var gravel = net.minecraft.world.level.block.Blocks.GRAVEL.defaultBlockState();
        var sand = net.minecraft.world.level.block.Blocks.SAND.defaultBlockState();
        var dirtPath = net.minecraft.world.level.block.Blocks.DIRT_PATH.defaultBlockState();

        // Hotbar block (slot index 2 -> human Slot 3)
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, grass, cobble).getString())
                .contains("Cobblestone").contains("(Slot 3)");
        // Convertible dirt_path over grass -> shovel on slot 0 -> Shovel • Slot 1
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, grass, dirtPath).getString())
                .contains("Dirt Path").contains("(Shovel • Slot 1)");
        // Non-convertible dirt_path over stone -> dirt on slot 4 -> Dirt • Slot 5
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, stone, dirtPath).getString())
                .contains("Dirt Path").contains("(Dirt • Slot 5)");
        // Non-convertible dirt_path over AIR hole -> dirt on slot 4 -> Dirt • Slot 5, or direct Dirt Path slot when held
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, air, dirtPath).getString())
                .contains("Dirt Path").contains("(Dirt • Slot 5)");
        net.minecraft.world.SimpleContainer invDirtInMain = new net.minecraft.world.SimpleContainer(36);
        invDirtInMain.setItem(14, new net.minecraft.world.item.ItemStack(Items.DIRT, 16));
        assertThat(PaveletContextualHud.formatTargetBlockHint(invDirtInMain, air, dirtPath).getString())
                .contains("Dirt Path").contains("(Dirt in Inv)");
        net.minecraft.world.SimpleContainer invDirtPathInMain = new net.minecraft.world.SimpleContainer(36);
        invDirtPathInMain.setItem(14, new net.minecraft.world.item.ItemStack(Items.DIRT_PATH, 16));
        assertThat(PaveletContextualHud.formatTargetBlockHint(invDirtPathInMain, air, dirtPath).getString())
                .contains("Dirt Path").contains("(In Inv)");
        assertThat(PaveletContextualHud.formatTargetBlockHint(new net.minecraft.world.SimpleContainer(36), air, dirtPath).getString())
                .contains("Dirt Path").contains("(Need Dirt)");
        // Present only in main inventory (slot 12) -> In Inv
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, grass, gravel).getString())
                .contains("Gravel").contains("(In Inv)");
        // Missing completely -> Missing
        assertThat(PaveletContextualHud.formatTargetBlockHint(inv, grass, sand).getString())
                .contains("Sand").contains("(Missing)");
        // Creative (null inventory) -> clean target name without slot suffix
        assertThat(PaveletContextualHud.formatTargetBlockHint(null, grass, cobble).getString())
                .contains("Target: ").contains("Cobblestone").doesNotContain("Slot");

        // Shovel only in main inventory (slot 15) vs missing shovel
        net.minecraft.world.SimpleContainer invNoHotbarShovel = new net.minecraft.world.SimpleContainer(36);
        net.minecraft.world.item.ItemStack invShovel = new net.minecraft.world.item.ItemStack(Items.WOODEN_SHOVEL);
        invShovel.set(DataComponents.MAX_DAMAGE, 59);
        invShovel.set(DataComponents.DAMAGE, 0);
        invNoHotbarShovel.setItem(15, invShovel);
        assertThat(PaveletContextualHud.formatTargetBlockHint(invNoHotbarShovel, grass, dirtPath).getString())
                .contains("(Shovel in Inv)");
        assertThat(PaveletContextualHud.formatTargetBlockHint(new net.minecraft.world.SimpleContainer(36), grass, dirtPath).getString())
                .contains("(Need Shovel)");
    }

    @Test
    @DisplayName("Onboarding plotting hints, ready action hints, bound tool tooltip, and palette share tooltip format cleanly")
    void testOnboardingHintsTooltipAndPaletteShare() {
        assertThat(PaveletContextualHud.formatPlottingOnboardingHint(0, false).getString())
                .contains("RMB").contains("Shift+Scroll");
        assertThat(PaveletContextualHud.formatPlottingOnboardingHint(1, true).getString())
                .contains("Creative").contains("1");

        assertThat(PaveletContextualHud.formatReadyActionHint(false, false, true).getString()).contains("2x Shift+RMB");
        assertThat(PaveletContextualHud.formatReadyActionHint(false, false, false).getString()).contains("Shift+RMB").doesNotContain("2x");
        assertThat(PaveletContextualHud.formatReadyActionHint(true, false, true).getString()).contains("Lock");
        assertThat(PaveletContextualHud.formatReadyActionHint(true, true, true).getString()).isEmpty();

        // Bound tool tooltip appends 1 line for bound tool and skips unrelated items
        var dataOff = com.pavelet.data.attachment.PlayerPaveletData.DEFAULT;
        var dataOn = dataOff.withEnabled(true);
        java.util.List<net.minecraft.network.chat.Component> shovelLines = new java.util.ArrayList<>();
        com.pavelet.client.hud.PaveletTooltipHandler.appendBoundToolTooltip(
                new net.minecraft.world.item.ItemStack(Items.WOODEN_SHOVEL), dataOff, "K", shovelLines);
        assertThat(shovelLines).hasSize(1);
        assertThat(shovelLines.get(0).getString()).contains("OFF").contains("[K]: Menu");

        java.util.List<net.minecraft.network.chat.Component> shovelOnLines = new java.util.ArrayList<>();
        com.pavelet.client.hud.PaveletTooltipHandler.appendBoundToolTooltip(
                new net.minecraft.world.item.ItemStack(Items.WOODEN_SHOVEL), dataOn, null, shovelOnLines);
        assertThat(shovelOnLines).hasSize(1);
        assertThat(shovelOnLines.get(0).getString())
                .contains("ON")
                .contains("/pvl menu")
                .doesNotContain("/pvl menu: Menu");

        java.util.List<net.minecraft.network.chat.Component> unrelatedLines = new java.util.ArrayList<>();
        com.pavelet.client.hud.PaveletTooltipHandler.appendBoundToolTooltip(
                new net.minecraft.world.item.ItemStack(Items.DIAMOND_PICKAXE), dataOn, "K", unrelatedLines);
        assertThat(unrelatedLines).isEmpty();

        // Palette weight share tooltip reflects smooth radial proportions and updates accurately when sibling entries change
        var palette = new java.util.ArrayList<>(com.pavelet.data.preset.PathPresetManager.FALLBACK_PRESET.palette());
        double coreShareBefore = com.pavelet.client.gui.PaletteRowRenderer.computeZoneEffectiveSharePercent(palette, 0);
        double borderShare = com.pavelet.client.gui.PaletteRowRenderer.computeZoneEffectiveSharePercent(palette, palette.size() - 1);
        assertThat(coreShareBefore).isBetween(70.0, 78.0);
        assertThat(borderShare).isGreaterThan(50.0);
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.formatWeightTooltip(palette, 0).getString())
                .contains("CORE").contains("%");

        // Changing a sibling entry's zone/weight immediately shifts row 0's recalculated share
        var row1 = palette.get(1);
        palette.set(1, new com.pavelet.data.preset.PaletteEntry(row1.blockId(), 100.0, com.pavelet.data.preset.PlacementZone.CORE));
        double coreShareAfter = com.pavelet.client.gui.PaletteRowRenderer.computeZoneEffectiveSharePercent(palette, 0);
        assertThat(coreShareAfter).isLessThan(coreShareBefore);
    }
}
