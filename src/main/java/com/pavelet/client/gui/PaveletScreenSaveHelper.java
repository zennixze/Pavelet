package com.pavelet.client.gui;

import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.ClientPresetSyncHelper;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.BindToolPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles saving and synchronization of screen settings for {@link PaveletPresetScreen}.
 */
public final class PaveletScreenSaveHelper {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaveletScreenSaveHelper.class);

    private PaveletScreenSaveHelper() {}

    /**
     * Applies Gameplay tab fields to config (8-arg overload preserved for backwards compatibility).
     */
    public static void applyGameplayConfig(
            PaveletConfig config,
            boolean remoteServer,
            int defaultRadius,
            int ticksPerBatch,
            int maxSegmentLength,
            int maxTotalPathLength,
            boolean requireMaterials,
            boolean consumeDurability
    ) {
        if (config == null) {
            return;
        }
        applyGameplayConfig(
                config,
                remoteServer,
                defaultRadius,
                ticksPerBatch,
                maxSegmentLength,
                maxTotalPathLength,
                requireMaterials,
                consumeDurability,
                config.survivalProximityMode,
                config.survivalReachDistance,
                config.survivalBlocksPerSecond,
                config.requireCorrectToolType,
                config.protectCoreZone
        );
    }

    /**
     * Applies Gameplay tab fields to config (13-arg overload preserved for backwards compatibility).
     */
    public static void applyGameplayConfig(
            PaveletConfig config,
            boolean remoteServer,
            int defaultRadius,
            int ticksPerBatch,
            int maxSegmentLength,
            int maxTotalPathLength,
            boolean requireMaterials,
            boolean consumeDurability,
            boolean survivalProximityMode,
            double survivalReachDistance,
            int survivalBlocksPerSecond,
            boolean requireCorrectToolType,
            boolean protectCoreZone
    ) {
        if (config == null) {
            return;
        }
        applyGameplayConfig(
                config,
                remoteServer,
                defaultRadius,
                ticksPerBatch,
                maxSegmentLength,
                maxTotalPathLength,
                requireMaterials,
                consumeDurability,
                survivalProximityMode,
                survivalReachDistance,
                survivalBlocksPerSecond,
                requireCorrectToolType,
                protectCoreZone,
                config.allowSurvivalAutoBuild
        );
    }

    /**
     * Applies Gameplay tab fields to config (14-arg overload preserved for backwards compatibility).
     */
    public static void applyGameplayConfig(
            PaveletConfig config,
            boolean remoteServer,
            int defaultRadius,
            int ticksPerBatch,
            int maxSegmentLength,
            int maxTotalPathLength,
            boolean requireMaterials,
            boolean consumeDurability,
            boolean survivalProximityMode,
            double survivalReachDistance,
            int survivalBlocksPerSecond,
            boolean requireCorrectToolType,
            boolean protectCoreZone,
            boolean allowSurvivalAutoBuild
    ) {
        if (config == null) {
            return;
        }
        applyGameplayConfig(
                config,
                remoteServer,
                defaultRadius,
                ticksPerBatch,
                maxSegmentLength,
                maxTotalPathLength,
                requireMaterials,
                consumeDurability,
                survivalProximityMode,
                survivalReachDistance,
                survivalBlocksPerSecond,
                requireCorrectToolType,
                protectCoreZone,
                allowSurvivalAutoBuild,
                config.allowCustomPlayerPresets
        );
    }

    /**
     * Applies all Gameplay tab fields to config (15-arg overload preserved for backwards compatibility).
     */
    public static void applyGameplayConfig(
            PaveletConfig config,
            boolean remoteServer,
            int defaultRadius,
            int ticksPerBatch,
            int maxSegmentLength,
            int maxTotalPathLength,
            boolean requireMaterials,
            boolean consumeDurability,
            boolean survivalProximityMode,
            double survivalReachDistance,
            int survivalBlocksPerSecond,
            boolean requireCorrectToolType,
            boolean protectCoreZone,
            boolean allowSurvivalAutoBuild,
            boolean allowCustomPlayerPresets
    ) {
        applyGameplayConfig(
                config,
                remoteServer,
                false,
                defaultRadius,
                ticksPerBatch,
                maxSegmentLength,
                maxTotalPathLength,
                requireMaterials,
                consumeDurability,
                survivalProximityMode,
                survivalReachDistance,
                survivalBlocksPerSecond,
                requireCorrectToolType,
                protectCoreZone,
                allowSurvivalAutoBuild,
                allowCustomPlayerPresets
        );
    }

    /**
     * Applies all Gameplay tab fields to config.
     * - Local / singleplayer: updates all fields.
     * - Vanilla remote server (Blueprint Mode): updates player preferences and local Blueprint geometry limits
     *   ({@code defaultRadius}, {@code maxSegmentLength}, {@code maxTotalPathLength}, {@code protectCoreZone}).
     * - Authoritative remote Pavelet server: updates only {@code defaultRadius}; all synced server rules remain untouched.
     */
    public static void applyGameplayConfig(
            PaveletConfig config,
            boolean remoteServer,
            boolean vanillaBlueprintRemote,
            int defaultRadius,
            int ticksPerBatch,
            int maxSegmentLength,
            int maxTotalPathLength,
            boolean requireMaterials,
            boolean consumeDurability,
            boolean survivalProximityMode,
            double survivalReachDistance,
            int survivalBlocksPerSecond,
            boolean requireCorrectToolType,
            boolean protectCoreZone,
            boolean allowSurvivalAutoBuild,
            boolean allowCustomPlayerPresets
    ) {
        if (config == null) {
            return;
        }
        config.defaultRadius = defaultRadius;
        if (!remoteServer) {
            config.ticksPerBatch = ticksPerBatch;
            config.maxSegmentLength = maxSegmentLength;
            config.maxTotalPathLength = maxTotalPathLength;
            config.requireMaterialsInSurvival = requireMaterials;
            config.consumeToolDurability = consumeDurability;
            config.survivalProximityMode = survivalProximityMode;
            config.survivalReachDistance = survivalReachDistance;
            config.survivalBlocksPerSecond = survivalBlocksPerSecond;
            config.requireCorrectToolType = requireCorrectToolType;
            config.protectCoreZone = protectCoreZone;
            config.allowSurvivalAutoBuild = allowSurvivalAutoBuild;
            config.allowCustomPlayerPresets = allowCustomPlayerPresets;
        } else if (vanillaBlueprintRemote) {
            config.maxSegmentLength = maxSegmentLength;
            config.maxTotalPathLength = maxTotalPathLength;
            config.protectCoreZone = protectCoreZone;
        }
    }

    /**
     * Validates that a tool identifier string parses cleanly and maps to a real non-air Minecraft item.
     */
    public static Identifier resolveValidBoundTool(String toolStr) {
        if (toolStr == null || toolStr.isBlank()) {
            return null;
        }
        String normalized = toolStr.trim();
        if (!normalized.contains(":")) {
            normalized = "minecraft:" + normalized;
        }
        Identifier toolId = Identifier.tryParse(normalized);
        if (toolId == null || !BuiltInRegistries.ITEM.containsKey(toolId)) {
            return null;
        }
        if (BuiltInRegistries.ITEM.getValue(toolId) == Items.AIR) {
            return null;
        }
        return toolId;
    }

    public static void saveAllSettings(PaveletPresetScreen screen) {
        Minecraft mc = screen.getMinecraftInstance();
        boolean remoteServer = PaveletGameplayTabHelper.isRemoteServerConnection(mc);
        boolean remoteAuthoritative = screen.isRemoteAuthoritativeServer();
        boolean remotePresetsLocked = screen.isRemoteServerPresetsLocked();

        // 1. Commit in-memory draft and persist dirty/deleted/reset presets
        screen.commitCurrentDraftToMemory();
        if (!remotePresetsLocked) {
            for (Identifier deletedId : screen.deletedPresetIds) {
                if (remoteAuthoritative) {
                    if (!PathPresetManager.isServerPreset(deletedId)) {
                        PathPresetManager.deletePersonalPresetFromConfig(deletedId);
                    }
                } else {
                    PathPresetManager.deletePresetFromConfig(deletedId);
                }
            }
            if (!remoteAuthoritative) {
                for (Identifier resetId : screen.resetPresetIds) {
                    PathPresetManager.resetBuiltinPreset(resetId);
                }
            }
            for (Identifier dirtyId : screen.dirtyPresetIds) {
                int idx = screen.findPresetIndex(dirtyId);
                if (idx >= 0) {
                    PathPreset dirtyPreset = screen.presets.get(idx);
                    if (remoteAuthoritative) {
                        if (!PathPresetManager.isServerPreset(dirtyId)) {
                            PathPresetManager.savePersonalPresetToConfig(dirtyPreset);
                        }
                    } else {
                        PathPresetManager.savePresetToConfig(dirtyPreset);
                    }
                }
            }
        }

        // 2. Sync active preset & radius ONLY when the user explicitly changed them
        if (!screen.presets.isEmpty() && screen.selectedIndex >= 0 && screen.selectedIndex < screen.presets.size()) {
            PathPreset selectedPreset = screen.presets.get(screen.selectedIndex);
            boolean presetChanged = screen.activePresetSelectionChanged
                    || screen.dirtyPresetIds.contains(selectedPreset.id())
                    || screen.resetPresetIds.contains(selectedPreset.id())
                    || !screen.deletedPresetIds.isEmpty();

            if (presetChanged) {
                ClientPresetSyncHelper.selectAndSyncPreset(mc, selectedPreset.id());
            }

            if (screen.activeRadiusEdited || screen.cfgDefaultRadiusEdited) {
                BlueprintProgressTracker.reset();
                int targetRadius = screen.activeRadiusEdited ? screen.activeRadius : screen.cfgDefaultRadius;
                if (mc != null && mc.player != null) {
                    var data = ClientInteractionHandler.getPlayerData(mc.player);
                    ClientInteractionHandler.setPlayerData(mc.player, data.withRadius(targetRadius));
                }
                if (ClientPlayNetworking.canSend(AdjustRadiusPayload.TYPE)) {
                    ClientPlayNetworking.send(new AdjustRadiusPayload(targetRadius));
                }
            }
        }

        // 3. Save General Config
        PaveletConfig config = PaveletConfig.getInstance();
        config.showWaypointPreview = screen.cfgShowWaypointPreview;
        config.showWaypointWidthPreview = screen.cfgShowWaypointWidthPreview;
        config.showDynamicGhostLine = screen.cfgShowGhostLine;
        config.ghostBlockStyle = PaveletConfig.normalizeGhostStyle(screen.cfgGhostBlockStyle);
        config.ghostBlockOpacity = screen.cfgGhostBlockOpacity;
        config.showGhostBlockFills = !PaveletConfig.GHOST_STYLE_WIREFRAME.equals(config.ghostBlockStyle);
        config.showCoopPreviews = screen.cfgShowCoopPreviews;
        config.showActionBarFeedback = screen.cfgShowActionBar;
        config.showContextualHud = screen.cfgShowContextualHud;
        config.interceptMouseScroll = screen.cfgInterceptScroll;
        config.invertScrollDirection = screen.cfgInvertScroll;
        config.enableBlueprintAutoPick = screen.cfgEnableAutoPick;
        config.confirmBeforeBuild = screen.cfgConfirmBeforeBuild;

        if (screen.cfgToolEdited && screen.cfgDefaultTool != null && !screen.cfgDefaultTool.isBlank()) {
            Identifier validToolId = resolveValidBoundTool(screen.cfgDefaultTool);
            if (validToolId != null) {
                config.defaultTool = validToolId.toString();
                if (mc != null && mc.player != null) {
                    var data = ClientInteractionHandler.getPlayerData(mc.player);
                    ClientInteractionHandler.setPlayerData(mc.player, data.withBoundTool(validToolId));
                }
                if (ClientPlayNetworking.canSend(BindToolPayload.TYPE)) {
                    ClientPlayNetworking.send(new BindToolPayload(validToolId));
                }
            } else {
                LOGGER.warn("[Pavelet] Ignored invalid or air bound tool identifier '{}'", screen.cfgDefaultTool);
            }
        }

        boolean vanillaBlueprintRemote = remoteServer && !remoteAuthoritative;
        applyGameplayConfig(
                config,
                remoteServer,
                vanillaBlueprintRemote,
                screen.cfgDefaultRadius,
                screen.cfgTicksPerBatch,
                screen.cfgMaxSegmentLength,
                screen.cfgMaxTotalLength,
                screen.cfgRequireMaterials,
                screen.cfgConsumeDurability,
                screen.cfgSurvivalProximityMode,
                screen.cfgSurvivalReachDistance,
                screen.cfgSurvivalBlocksPerSecond,
                screen.cfgRequireCorrectToolType,
                screen.cfgProtectCoreZone,
                screen.cfgAllowSurvivalAutoBuild,
                screen.cfgAllowCustomPlayerPresets
        );

        config.validate();
        PaveletConfig.save();
        if (!remoteServer) {
            PathBuildQueue.getInstance().setBatchBudget(config.ticksPerBatch);
        }
        ClientWaypointSession.getInstance().invalidateCache();
        ClientActiveBuildState.getInstance().invalidateCache();
        ClientInteractionHandler.resetPendingBuildConfirm();
        LOGGER.info("[Pavelet] Saved in-game configuration settings (remoteServer={}, remotePresetsLocked={}).",
                remoteServer, remotePresetsLocked);
    }
}
