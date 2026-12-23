package com.pavelet.server.session;

import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PresetValidator;
import com.pavelet.server.permission.PaveletPermissions;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks session-scoped validated personal presets submitted by connected players.
 * Never persisted to server disk; cleared automatically on disconnect, reload revocation, or server stop.
 */
public final class ServerCustomPresetManager {

    private static final Map<UUID, PathPreset> ACTIVE_PERSONAL_PRESETS = new ConcurrentHashMap<>();

    public record ResolvedPreset(PathPreset preset, boolean isPersonal, boolean missingOrDisallowed) {}

    private ServerCustomPresetManager() {}

    /**
     * Checks whether the server currently allows the given player to use personal presets.
     */
    public static boolean isPlayerAllowedCustomPresets(ServerPlayer player) {
        if (!PaveletConfig.getInstance().allowCustomPlayerPresets) {
            return false;
        }
        return player == null || PaveletPermissions.check(player, PaveletPermissions.PAVELET_CUSTOM_PRESET, 0);
    }

    public static void setPersonalPreset(UUID playerId, PathPreset sanitizedPreset) {
        if (playerId != null && sanitizedPreset != null) {
            ACTIVE_PERSONAL_PRESETS.put(playerId, sanitizedPreset);
        }
    }

    public static PathPreset getPersonalPreset(UUID playerId) {
        return playerId != null ? ACTIVE_PERSONAL_PRESETS.get(playerId) : null;
    }

    public static boolean hasMatchingPersonalPreset(UUID playerId, Identifier presetId) {
        if (playerId == null || presetId == null) {
            return false;
        }
        PathPreset personal = ACTIVE_PERSONAL_PRESETS.get(playerId);
        return personal != null && presetId.equals(personal.id());
    }

    public static void clearPersonalPreset(UUID playerId) {
        if (playerId != null) {
            ACTIVE_PERSONAL_PRESETS.remove(playerId);
        }
    }

    public static void clearAll() {
        ACTIVE_PERSONAL_PRESETS.clear();
    }

    /**
     * Re-validates a player's active personal preset after a server config/preset reload.
     * Clears the personal preset if custom presets are now disallowed, ID collides with a newly loaded
     * server preset, or the preset fails re-validation.
     *
     * @return true if an active personal preset was revoked/cleared
     */
    public static boolean revalidateOrClearOnReload(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        PathPreset existing = ACTIVE_PERSONAL_PRESETS.get(uuid);
        if (existing == null) {
            return false;
        }
        if (!isPlayerAllowedCustomPresets(player)
                || PathPresetManager.hasPreset(existing.id())
                || !PresetValidator.validatePersonalPreset(existing).valid()) {
            ACTIVE_PERSONAL_PRESETS.remove(uuid);
            return true;
        }
        return false;
    }

    /**
     * Resolves a player's active preset ID against server presets first (server always takes precedence),
     * then against the player's validated session personal preset (re-checking current config & permissions).
     */
    public static ResolvedPreset resolvePreset(ServerPlayer player, Identifier presetId) {
        if (presetId == null) {
            return new ResolvedPreset(PathPresetManager.FALLBACK_PRESET, false, false);
        }
        if (PathPresetManager.hasPreset(presetId)) {
            return new ResolvedPreset(PathPresetManager.getPreset(presetId), false, false);
        }
        if (player == null) {
            return new ResolvedPreset(null, false, true);
        }

        UUID uuid = player.getUUID();
        PathPreset personal = ACTIVE_PERSONAL_PRESETS.get(uuid);
        if (personal != null && presetId.equals(personal.id())) {
            if (isPlayerAllowedCustomPresets(player)) {
                return new ResolvedPreset(personal, true, false);
            }
            ACTIVE_PERSONAL_PRESETS.remove(uuid);
        }
        return new ResolvedPreset(null, false, true);
    }
}
