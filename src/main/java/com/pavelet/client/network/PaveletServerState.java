package com.pavelet.client.network;

import com.pavelet.client.gui.PaveletGameplayTabHelper;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.SyncCustomPresetPayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/**
 * Tracks whether the connected server supports Pavelet server-authoritative actions
 * or if the client should run in Blueprint Mode, and holds synced remote server rules.
 */
public final class PaveletServerState {

    public enum Mode {
        FULL_SERVER,
        BLUEPRINT_MODE
    }

    private static Mode currentMode = Mode.FULL_SERVER;
    private static boolean stencilLocked = false;
    private static SyncServerConfigPayload syncedServerConfig = null;

    private PaveletServerState() {}

    /**
     * Re-evaluates whether the current server supports Pavelet C2S networking.
     */
    public static synchronized void refreshServerCapability() {
        boolean canSend = ClientPlayNetworking.canSend(WaypointActionPayload.TYPE);
        currentMode = canSend ? Mode.FULL_SERVER : Mode.BLUEPRINT_MODE;
        if (currentMode == Mode.BLUEPRINT_MODE) {
            syncedServerConfig = null;
        }
    }

    public static synchronized Mode getCurrentMode() {
        return currentMode;
    }

    public static synchronized void setMode(Mode mode) {
        currentMode = mode != null ? mode : Mode.FULL_SERVER;
        if (currentMode == Mode.BLUEPRINT_MODE) {
            syncedServerConfig = null;
        }
    }

    public static synchronized boolean isBlueprintMode() {
        return currentMode == Mode.BLUEPRINT_MODE;
    }

    public static synchronized boolean isServerAuthoritative() {
        return currentMode == Mode.FULL_SERVER;
    }

    /**
     * Pure predicate returning true when the player operates in visual-only Blueprint Stencil mode:
     * either on a non-Pavelet server ({@link Mode#BLUEPRINT_MODE}), or on a Pavelet server where
     * {@code allowSurvivalAutoBuild} is disabled and the player is not in Creative mode.
     */
    public static boolean isVisualBlueprintOnly(
            boolean isBlueprintMode,
            boolean isCreative,
            boolean allowSurvivalAutoBuild
    ) {
        return isBlueprintMode || (!isCreative && !allowSurvivalAutoBuild);
    }

    /**
     * Returns true if the local player should use manual Blueprint Stencil guidance instead of
     * server auto-build confirmation.
     */
    public static boolean isVisualBlueprintOnly(Player player) {
        boolean isCreative = player != null && (player.isCreative() || player.getAbilities().instabuild);
        return isVisualBlueprintOnly(isBlueprintMode(), isCreative, getEffectiveConfig().allowSurvivalAutoBuild);
    }

    public static synchronized boolean isStencilLocked() {
        return stencilLocked;
    }

    public static synchronized void setStencilLocked(boolean locked) {
        stencilLocked = locked;
        if (!locked) {
            BlueprintProgressTracker.reset();
        }
    }

    public static synchronized void setSyncedServerConfig(SyncServerConfigPayload config) {
        syncedServerConfig = config;
    }

    public static synchronized SyncServerConfigPayload getSyncedServerConfig() {
        return syncedServerConfig;
    }

    public static synchronized void clearSyncedServerConfig() {
        syncedServerConfig = null;
    }

    /**
     * Pure predicate returning true when a personal preset can be synced to and executed by the remote server.
     */
    public static boolean canSyncPersonalPresetToServer(
            boolean isBlueprintMode,
            SyncServerConfigPayload syncedConfig,
            boolean canSendCustomPresetPayload
    ) {
        return !isBlueprintMode
                && canSendCustomPresetPayload
                && syncedConfig != null
                && syncedConfig.playerCanUseCustomPresets();
    }

    /**
     * Returns true when the connected Pavelet server permits personal presets for this player
     * and supports the {@link SyncCustomPresetPayload} channel.
     */
    public static boolean canSyncPersonalPresetToServer() {
        boolean canSend = false;
        try {
            canSend = ClientPlayNetworking.canSend(SyncCustomPresetPayload.TYPE);
        } catch (Throwable ignored) {
            // Headless unit test environment
        }
        return canSyncPersonalPresetToServer(isBlueprintMode(), getSyncedServerConfig(), canSend);
    }

    /**
     * Pure predicate returning true when the player is allowed to create, edit, and select personal presets.
     * Always true locally and in Visual Blueprint mode; on authoritative remote servers requires server permission.
     */
    public static boolean canUsePersonalPresets(
            boolean isRemoteServer,
            boolean isBlueprintMode,
            boolean isVisualBlueprintOnly,
            SyncServerConfigPayload syncedConfig,
            boolean canSendCustomPresetPayload
    ) {
        if (!isRemoteServer || isBlueprintMode || isVisualBlueprintOnly) {
            return true;
        }
        return canSyncPersonalPresetToServer(false, syncedConfig, canSendCustomPresetPayload);
    }

    /**
     * Returns true if the local player can create, edit, and use personal presets in their current session.
     */
    public static boolean canUsePersonalPresets(Minecraft client) {
        boolean remote = PaveletGameplayTabHelper.isRemoteServerConnection(client);
        if (!remote) {
            return true;
        }
        boolean blueprint = isBlueprintMode();
        boolean visualOnly = client != null && client.player != null && isVisualBlueprintOnly(client.player);
        boolean canSend = false;
        try {
            canSend = ClientPlayNetworking.canSend(SyncCustomPresetPayload.TYPE);
        } catch (Throwable ignored) {
            // Headless unit test environment
        }
        return canUsePersonalPresets(true, blueprint, visualOnly, getSyncedServerConfig(), canSend);
    }

    /**
     * Pure predicate determining whether GroundScanner should allow matching blocks via preset palette membership
     * ({@code preset.containsBlock}). Disabled for personal presets executing on a remote authoritative server
     * so client previews match server-side anti-grief terrain scanning 1:1.
     */
    public static boolean shouldAllowPaletteBlockMatch(
            boolean isRemoteServer,
            boolean isServerAuthoritative,
            boolean isVisualBlueprintOnly,
            boolean isPersonalLocalPreset
    ) {
        if (isRemoteServer && isServerAuthoritative && !isVisualBlueprintOnly && isPersonalLocalPreset) {
            return false;
        }
        return true;
    }

    /**
     * Returns whether client-side terrain scanning should permit palette-block ground matching for {@code preset}.
     */
    public static boolean shouldAllowPaletteBlockMatch(PathPreset preset) {
        if (preset == null || preset.id() == null) {
            return true;
        }
        try {
            Minecraft client = Minecraft.getInstance();
            boolean remote = PaveletGameplayTabHelper.isRemoteServerConnection(client);
            boolean visualOnly = client != null && client.player != null && isVisualBlueprintOnly(client.player);
            return shouldAllowPaletteBlockMatch(
                    remote,
                    isServerAuthoritative(),
                    visualOnly,
                    PathPresetManager.isPersonalLocalPreset(preset.id())
            );
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Returns the effective configuration for gameplay rules on the client:
     * uses server-synced rules when connected to a Pavelet server, otherwise local config.
     */
    public static synchronized PaveletConfig getEffectiveConfig() {
        PaveletConfig local = PaveletConfig.getInstance();
        if (currentMode == Mode.FULL_SERVER && syncedServerConfig != null) {
            return syncedServerConfig.toEffectiveConfig(local);
        }
        return local;
    }
}
