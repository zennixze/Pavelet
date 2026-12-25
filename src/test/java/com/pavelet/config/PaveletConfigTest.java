package com.pavelet.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletConfigTest {

    @Test
    @DisplayName("PaveletConfig has correct default values")
    void testDefaultValues() {
        PaveletConfig config = new PaveletConfig();

        // Client options
        assertThat(config.showWaypointPreview).isTrue();
        assertThat(config.showWaypointWidthPreview).isTrue();
        assertThat(config.showDynamicGhostLine).isTrue();
        assertThat(config.ghostBlockStyle).isEqualTo(PaveletConfig.GHOST_STYLE_TEXTURED);
        assertThat(config.ghostBlockOpacity).isEqualTo(PaveletConfig.DEFAULT_GHOST_OPACITY);
        assertThat(config.showGhostBlockFills).isTrue();
        assertThat(config.showContextualHud).isTrue();
        assertThat(config.showActionBarFeedback).isTrue();
        assertThat(config.interceptMouseScroll).isTrue();
        assertThat(config.invertScrollDirection).isFalse();
        assertThat(config.enableBlueprintAutoPick).isFalse();
        assertThat(config.confirmBeforeBuild).isTrue();

        // Gameplay / Server defaults
        assertThat(config.defaultTool).isEqualTo("minecraft:wooden_shovel");
        assertThat(config.defaultRadius).isEqualTo(3);
        assertThat(config.ticksPerBatch).isEqualTo(50);
        assertThat(config.maxSegmentLength).isEqualTo(128);
        assertThat(config.maxTotalPathLength).isEqualTo(512);
        assertThat(config.requireMaterialsInSurvival).isTrue();
        assertThat(config.consumeToolDurability).isTrue();
        assertThat(config.survivalProximityMode).isTrue();
        assertThat(config.survivalReachDistance).isEqualTo(4.5);
        assertThat(config.survivalBlocksPerSecond).isEqualTo(2);
        assertThat(config.requireCorrectToolType).isTrue();
        assertThat(config.allowSurvivalAutoBuild).isTrue();
    }

    @Test
    @DisplayName("PaveletConfig roundtrips through JSON serialization/deserialization")
    void testJsonSerializationRoundtrip() {
        PaveletConfig original = new PaveletConfig();
        original.showWaypointPreview = false;
        original.showWaypointWidthPreview = false;
        original.showDynamicGhostLine = false;
        original.ghostBlockStyle = PaveletConfig.GHOST_STYLE_TINTED;
        original.ghostBlockOpacity = 0.70f;
        original.showContextualHud = false;
        original.showActionBarFeedback = false;
        original.interceptMouseScroll = false;
        original.invertScrollDirection = true;
        original.enableBlueprintAutoPick = true;
        original.confirmBeforeBuild = false;
        original.defaultTool = "minecraft:diamond_shovel";
        original.defaultRadius = 4;
        original.ticksPerBatch = 100;
        original.maxSegmentLength = 64;
        original.maxTotalPathLength = 256;
        original.requireMaterialsInSurvival = false;
        original.consumeToolDurability = false;
        original.survivalProximityMode = false;
        original.survivalReachDistance = 5.5;
        original.survivalBlocksPerSecond = 4;
        original.requireCorrectToolType = false;
        original.allowSurvivalAutoBuild = false;

        String json = original.toJson();
        assertThat(json).isNotBlank();

        PaveletConfig deserialized = PaveletConfig.fromJson(json);

        assertThat(deserialized.showWaypointPreview).isFalse();
        assertThat(deserialized.showWaypointWidthPreview).isFalse();
        assertThat(deserialized.showDynamicGhostLine).isFalse();
        assertThat(deserialized.ghostBlockStyle).isEqualTo(PaveletConfig.GHOST_STYLE_TINTED);
        assertThat(deserialized.ghostBlockOpacity).isEqualTo(0.70f);
        assertThat(deserialized.showGhostBlockFills).isTrue();
        assertThat(deserialized.showContextualHud).isFalse();
        assertThat(deserialized.showActionBarFeedback).isFalse();
        assertThat(deserialized.interceptMouseScroll).isFalse();
        assertThat(deserialized.invertScrollDirection).isTrue();
        assertThat(deserialized.enableBlueprintAutoPick).isTrue();
        assertThat(deserialized.confirmBeforeBuild).isFalse();
        assertThat(deserialized.defaultTool).isEqualTo("minecraft:diamond_shovel");
        assertThat(deserialized.defaultRadius).isEqualTo(4);
        assertThat(deserialized.ticksPerBatch).isEqualTo(100);
        assertThat(deserialized.maxSegmentLength).isEqualTo(64);
        assertThat(deserialized.maxTotalPathLength).isEqualTo(256);
        assertThat(deserialized.requireMaterialsInSurvival).isFalse();
        assertThat(deserialized.consumeToolDurability).isFalse();
        assertThat(deserialized.survivalProximityMode).isFalse();
        assertThat(deserialized.survivalReachDistance).isEqualTo(5.5);
        assertThat(deserialized.survivalBlocksPerSecond).isEqualTo(4);
        assertThat(deserialized.requireCorrectToolType).isFalse();
        assertThat(deserialized.allowSurvivalAutoBuild).isFalse();
    }

    @Test
    @DisplayName("PaveletConfig validates and clamps out-of-range values")
    void testRangeClampingAndValidation() {
        PaveletConfig config = new PaveletConfig();

        // Under-bounds
        config.defaultRadius = 0;
        config.ticksPerBatch = 1;
        config.maxSegmentLength = -10;
        config.maxTotalPathLength = 0;
        config.defaultTool = "";
        config.survivalReachDistance = 0.5;
        config.survivalBlocksPerSecond = -1;

        config.validate();

        assertThat(config.defaultRadius).isEqualTo(1);
        assertThat(config.ticksPerBatch).isEqualTo(5);
        assertThat(config.maxSegmentLength).isEqualTo(1);
        assertThat(config.maxTotalPathLength).isEqualTo(1);
        assertThat(config.defaultTool).isEqualTo("minecraft:wooden_shovel");
        assertThat(config.survivalReachDistance).isEqualTo(2.0);
        assertThat(config.survivalBlocksPerSecond).isEqualTo(1);

        // Over-bounds
        config.defaultRadius = 10;
        config.ticksPerBatch = 1000;
        config.defaultTool = null;
        config.survivalReachDistance = 100.0;
        config.survivalBlocksPerSecond = 999;

        config.validate();

        assertThat(config.defaultRadius).isEqualTo(5);
        assertThat(config.ticksPerBatch).isEqualTo(500);
        assertThat(config.defaultTool).isEqualTo("minecraft:wooden_shovel");
        assertThat(config.survivalReachDistance).isEqualTo(6.0);
        assertThat(config.survivalBlocksPerSecond).isEqualTo(10);
    }

    @Test
    @DisplayName("PaveletConfig provides non-null singleton instance and handles load/save gracefully")
    void testSingletonInstanceAndHandler() {
        assertThat(PaveletConfig.getInstance()).isNotNull();
        PaveletConfig.load();
        PaveletConfig.save();
        assertThat(PaveletConfig.getInstance()).isNotNull();
    }

    @Test
    @DisplayName("setInstance synchronizes ticksPerBatch to PathBuildQueue batch budget")
    void testSetInstanceSyncsBatchBudget() {
        PaveletConfig config = new PaveletConfig();
        config.ticksPerBatch = 75;
        PaveletConfig.setInstance(config);

        assertThat(com.pavelet.core.generator.PathBuildQueue.getInstance().getBatchBudget()).isEqualTo(75);
    }

    @Test
    @DisplayName("showContextualHud and showActionBarFeedback serialize and deserialize independently")
    void testContextualHudAndActionBarFeedbackIndependentSerialization() {
        // Case 1: Contextual HUD enabled, Action Bar Feedback disabled
        PaveletConfig config1 = new PaveletConfig();
        config1.showContextualHud = true;
        config1.showActionBarFeedback = false;

        String json1 = config1.toJson();
        PaveletConfig loaded1 = PaveletConfig.fromJson(json1);

        assertThat(loaded1.showContextualHud).isTrue();
        assertThat(loaded1.showActionBarFeedback).isFalse();

        // Case 2: Contextual HUD disabled, Action Bar Feedback enabled
        PaveletConfig config2 = new PaveletConfig();
        config2.showContextualHud = false;
        config2.showActionBarFeedback = true;

        String json2 = config2.toJson();
        PaveletConfig loaded2 = PaveletConfig.fromJson(json2);

        assertThat(loaded2.showContextualHud).isFalse();
        assertThat(loaded2.showActionBarFeedback).isTrue();
    }

    @Test
    @DisplayName("showContextualHud and showActionBarFeedback preserve separate states on mutation")
    void testContextualHudAndActionBarFeedbackStatePreservation() {
        PaveletConfig config = new PaveletConfig();
        config.showContextualHud = true;
        config.showActionBarFeedback = true;

        // Toggle only contextual HUD
        config.showContextualHud = false;
        assertThat(config.showContextualHud).isFalse();
        assertThat(config.showActionBarFeedback).isTrue();

        // Toggle only action bar feedback
        config.showActionBarFeedback = false;
        config.showContextualHud = true;
        assertThat(config.showContextualHud).isTrue();
        assertThat(config.showActionBarFeedback).isFalse();
    }

    @Test
    @DisplayName("Remote server detection and Gameplay tab save guard preserve server rules on remote servers")
    void testRemoteServerGameplayConfigGuard() {
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isRemoteServerConnection(false, false)).isFalse();
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isRemoteServerConnection(true, true)).isFalse();
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isRemoteServerConnection(true, false)).isTrue();

        PaveletConfig config = new PaveletConfig();
        com.pavelet.client.gui.PaveletScreenSaveHelper.applyGameplayConfig(
                config, true, 4, 200, 32, 128, false, false
        );
        // Only player defaultRadius updates on remote server; 5 server rules remain intact
        assertThat(config.defaultRadius).isEqualTo(4);
        assertThat(config.ticksPerBatch).isEqualTo(50);
        assertThat(config.maxSegmentLength).isEqualTo(128);
        assertThat(config.maxTotalPathLength).isEqualTo(512);
        assertThat(config.requireMaterialsInSurvival).isTrue();
        assertThat(config.consumeToolDurability).isTrue();

        // Local / singleplayer applies all fields
        com.pavelet.client.gui.PaveletScreenSaveHelper.applyGameplayConfig(
                config, false, 2, 100, 64, 256, false, false
        );
        assertThat(config.defaultRadius).isEqualTo(2);
        assertThat(config.ticksPerBatch).isEqualTo(100);
        assertThat(config.maxSegmentLength).isEqualTo(64);
        assertThat(config.maxTotalPathLength).isEqualTo(256);
        assertThat(config.requireMaterialsInSurvival).isFalse();
        assertThat(config.consumeToolDurability).isFalse();

        // Extended 14-arg overload guards ALL server rules including allowSurvivalAutoBuild on remote servers
        PaveletConfig remoteCfg = new PaveletConfig();
        com.pavelet.client.gui.PaveletScreenSaveHelper.applyGameplayConfig(
                remoteCfg, true, 5, 250, 32, 128, false, false, false, 6.0, 8, false, false, false
        );
        assertThat(remoteCfg.defaultRadius).isEqualTo(5);
        assertThat(remoteCfg.survivalProximityMode).isTrue();
        assertThat(remoteCfg.survivalReachDistance).isEqualTo(4.5);
        assertThat(remoteCfg.survivalBlocksPerSecond).isEqualTo(2);
        assertThat(remoteCfg.requireCorrectToolType).isTrue();
        assertThat(remoteCfg.protectCoreZone).isTrue();
        assertThat(remoteCfg.allowSurvivalAutoBuild).isTrue();

        // And applies all server rules locally
        com.pavelet.client.gui.PaveletScreenSaveHelper.applyGameplayConfig(
                remoteCfg, false, 2, 150, 48, 256, false, false, false, 5.5, 6, false, false, false
        );
        assertThat(remoteCfg.survivalProximityMode).isFalse();
        assertThat(remoteCfg.survivalReachDistance).isEqualTo(5.5);
        assertThat(remoteCfg.survivalBlocksPerSecond).isEqualTo(6);
        assertThat(remoteCfg.requireCorrectToolType).isFalse();
        assertThat(remoteCfg.protectCoreZone).isFalse();
        assertThat(remoteCfg.allowSurvivalAutoBuild).isFalse();

        // Vanilla server (Blueprint Mode) helper & save guard: allows local Blueprint geometry settings
        // (defaultRadius, maxSegmentLength, maxTotalPathLength, protectCoreZone) while keeping auto-build server rules untouched
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isVanillaBlueprintRemote(true, false)).isTrue();
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isVanillaBlueprintRemote(true, true)).isFalse();
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isRemoteAuthoritativeRulesLocked(true, true)).isTrue();
        assertThat(com.pavelet.client.gui.PaveletGameplayTabHelper.isRemoteAuthoritativeRulesLocked(true, false)).isFalse();

        PaveletConfig vanillaBpCfg = new PaveletConfig();
        com.pavelet.client.gui.PaveletScreenSaveHelper.applyGameplayConfig(
                vanillaBpCfg, true, true, 4, 250, 96, 384, false, false, false, 6.0, 8, false, false, false, false
        );
        assertThat(vanillaBpCfg.defaultRadius).isEqualTo(4);
        assertThat(vanillaBpCfg.maxSegmentLength).isEqualTo(96);
        assertThat(vanillaBpCfg.maxTotalPathLength).isEqualTo(384);
        assertThat(vanillaBpCfg.protectCoreZone).isFalse();
        // Auto-build-only server rules remain intact on vanilla remote servers
        assertThat(vanillaBpCfg.ticksPerBatch).isEqualTo(50);
        assertThat(vanillaBpCfg.requireMaterialsInSurvival).isTrue();
        assertThat(vanillaBpCfg.allowSurvivalAutoBuild).isTrue();
    }

    @Test
    @DisplayName("Ghost style and opacity validate, cycle, and migrate legacy showGhostBlockFills=false")
    void testGhostStyleValidationCyclingAndLegacyMigration() {
        // Style normalization & cycling
        assertThat(PaveletConfig.normalizeGhostStyle(null)).isEqualTo(PaveletConfig.GHOST_STYLE_TEXTURED);
        assertThat(PaveletConfig.normalizeGhostStyle("unknown")).isEqualTo(PaveletConfig.GHOST_STYLE_TEXTURED);
        assertThat(PaveletConfig.normalizeGhostStyle("TINTED")).isEqualTo(PaveletConfig.GHOST_STYLE_TINTED);
        assertThat(PaveletConfig.normalizeGhostStyle("wireframe")).isEqualTo(PaveletConfig.GHOST_STYLE_WIREFRAME);

        assertThat(PaveletConfig.cycleGhostStyle(PaveletConfig.GHOST_STYLE_TEXTURED)).isEqualTo(PaveletConfig.GHOST_STYLE_TINTED);
        assertThat(PaveletConfig.cycleGhostStyle(PaveletConfig.GHOST_STYLE_TINTED)).isEqualTo(PaveletConfig.GHOST_STYLE_WIREFRAME);
        assertThat(PaveletConfig.cycleGhostStyle(PaveletConfig.GHOST_STYLE_WIREFRAME)).isEqualTo(PaveletConfig.GHOST_STYLE_TEXTURED);

        assertThat(PaveletConfig.formatGhostStyleLabel(PaveletConfig.GHOST_STYLE_TEXTURED)).isEqualTo("Textured");
        assertThat(PaveletConfig.formatGhostStyleLabel(PaveletConfig.GHOST_STYLE_TINTED)).isEqualTo("Tinted");
        assertThat(PaveletConfig.formatGhostStyleLabel(PaveletConfig.GHOST_STYLE_WIREFRAME)).isEqualTo("Wireframe");

        // Opacity clamping & NaN guard
        PaveletConfig cfg = new PaveletConfig();
        cfg.ghostBlockOpacity = 0.05f;
        cfg.validate();
        assertThat(cfg.ghostBlockOpacity).isEqualTo(PaveletConfig.MIN_GHOST_OPACITY);

        cfg.ghostBlockOpacity = 1.50f;
        cfg.validate();
        assertThat(cfg.ghostBlockOpacity).isEqualTo(PaveletConfig.MAX_GHOST_OPACITY);

        cfg.ghostBlockOpacity = Float.NaN;
        cfg.validate();
        assertThat(cfg.ghostBlockOpacity).isEqualTo(PaveletConfig.DEFAULT_GHOST_OPACITY);

        // Legacy JSON migration: old config with showGhostBlockFills=false and no ghostBlockStyle -> wireframe
        String legacyWireframeJson = "{\"showWaypointPreview\":true,\"showGhostBlockFills\":false}";
        PaveletConfig migratedWireframe = PaveletConfig.fromJson(legacyWireframeJson);
        assertThat(migratedWireframe.ghostBlockStyle).isEqualTo(PaveletConfig.GHOST_STYLE_WIREFRAME);
        assertThat(migratedWireframe.showGhostBlockFills).isFalse();

        // Legacy JSON with explicit null ghostBlockStyle and showGhostBlockFills=false also migrates to wireframe
        String explicitNullStyleJson = "{\"showWaypointPreview\":true,\"ghostBlockStyle\":null,\"showGhostBlockFills\":false}";
        PaveletConfig migratedNullStyle = PaveletConfig.fromJson(explicitNullStyleJson);
        assertThat(migratedNullStyle.ghostBlockStyle).isEqualTo(PaveletConfig.GHOST_STYLE_WIREFRAME);
        assertThat(migratedNullStyle.showGhostBlockFills).isFalse();

        // Legacy JSON with showGhostBlockFills=true upgrades seamlessly to default textured & confirmBeforeBuild=true
        String legacyFillsOnJson = "{\"showWaypointPreview\":true,\"showGhostBlockFills\":true}";
        PaveletConfig migratedTextured = PaveletConfig.fromJson(legacyFillsOnJson);
        assertThat(migratedTextured.ghostBlockStyle).isEqualTo(PaveletConfig.GHOST_STYLE_TEXTURED);
        assertThat(migratedTextured.showGhostBlockFills).isTrue();
        assertThat(migratedTextured.confirmBeforeBuild).isTrue();
    }
}
