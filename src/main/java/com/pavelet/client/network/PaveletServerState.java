package com.pavelet.client.network;

import com.pavelet.config.PaveletConfig;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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
            com.pavelet.client.session.BlueprintProgressTracker.reset();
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
