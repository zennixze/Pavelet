package com.pavelet.client.hud;

import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PathPreset;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Manages client Action Bar HUD overlay notifications and audio cue feedback.
 */
@Environment(EnvType.CLIENT)
public final class PaveletHudOverlay {

    private static final Component TOGGLE_ON_MSG = Component.translatable("pavelet.hud.toggle_on");
    private static final Component TOGGLE_OFF_MSG = Component.translatable("pavelet.hud.toggle_off");
    private static final Component[] RADIUS_MSG_CACHE = new Component[6];

    private PaveletHudOverlay() {
        // Utility class
    }

    static {
        for (int r = 1; r <= 5; r++) {
            RADIUS_MSG_CACHE[r] = Component.translatable("pavelet.hud.radius_changed", r);
        }
    }

    public static Component getModeToggleMessage(boolean enabled) {
        return enabled ? TOGGLE_ON_MSG : TOGGLE_OFF_MSG;
    }

    /**
     * Resolves a localized display name for a preset using its translationKey when available,
     * falling back cleanly to the preset's literal name or identifier path.
     */
    public static String resolvePresetDisplayName(PathPreset preset, Identifier fallbackId) {
        if (preset == null) {
            return fallbackId != null ? fallbackId.getPath() : "Unknown";
        }
        String key = preset.translationKey();
        if (key != null && !key.isBlank()) {
            try {
                if (net.minecraft.locale.Language.getInstance().has(key)) {
                    String translated = I18n.get(key);
                    if (translated != null && !translated.isBlank() && !translated.equals(key)) {
                        return translated;
                    }
                }
            } catch (Throwable ignored) {
                // Safe fallback when invoked outside client language bootstrap (e.g. unit tests)
            }
        }
        if (preset.name() != null && !preset.name().isBlank()) {
            return preset.name();
        }
        if (preset.id() != null) {
            return preset.id().getPath();
        }
        return fallbackId != null ? fallbackId.getPath() : "Unknown";
    }

    public static Component getPresetSelectedMessage(Identifier presetId, String presetName) {
        String name = (presetName != null && !presetName.isEmpty()) ? presetName : (presetId != null ? presetId.getPath() : "Unknown");
        return Component.translatable("pavelet.hud.preset_selected", name);
    }

    public static Component getRadiusChangedMessage(int radius) {
        if (radius >= 1 && radius <= 5) {
            return RADIUS_MSG_CACHE[radius];
        }
        return Component.translatable("pavelet.hud.radius_changed", radius);
    }

    public static Component getMissingMaterialsMessage(String materialName, int count) {
        return Component.translatable("pavelet.hud.missing_materials", materialName != null ? materialName : "items", count);
    }

    public static Component getWaypointAddedMessage(BlockPos pos, int totalWaypoints) {
        String coord = pos != null ? pos.toShortString() : "unknown";
        return Component.translatable("pavelet.hud.waypoint_added", totalWaypoints, coord);
    }

    public static Component getWaypointUndoMessage(BlockPos pos, int remainingWaypoints) {
        String coord = pos != null ? pos.toShortString() : "unknown";
        return Component.translatable("pavelet.hud.waypoint_undo", coord, remainingWaypoints);
    }

    public static Component getWaypointClearedMessage(int clearedCount) {
        return Component.translatable("pavelet.hud.waypoint_cleared", clearedCount);
    }

    public static Component getWaypointConfirmedMessage(int totalWaypoints) {
        return Component.translatable("pavelet.hud.waypoint_confirmed", totalWaypoints);
    }

    public static void showModeToggle(Player player, boolean enabled) {
        showActionBar(player, getModeToggleMessage(enabled));
    }

    public static void showPresetSelected(Player player, Identifier presetId, String presetName) {
        showActionBar(player, getPresetSelectedMessage(presetId, presetName));
    }

    public static void showRadiusChanged(Player player, int radius) {
        showActionBar(player, getRadiusChangedMessage(radius));
    }

    public static void showWaypointAdded(Player player, BlockPos pos, int totalWaypoints) {
        showActionBar(player, getWaypointAddedMessage(pos, totalWaypoints));
        playWaypointAddSound(player);
    }

    public static void showWaypointUndo(Player player, BlockPos pos, int remainingWaypoints) {
        showActionBar(player, getWaypointUndoMessage(pos, remainingWaypoints));
        playWaypointUndoSound(player);
    }

    public static void showWaypointConfirmed(Player player, int totalWaypoints) {
        showActionBar(player, getWaypointConfirmedMessage(totalWaypoints));
        playWaypointConfirmSound(player);
    }

    public static void showErrorMessage(Player player, Component message) {
        showActionBar(player, message);
        playErrorSound(player);
    }

    public static final long TEMPORARY_NOTIFICATION_DURATION_MS = 2500L;
    public static final long CONFIRM_CHIME_DEDUPE_WINDOW_MS = 400L;
    private static volatile long notificationExpiryTime = 0L;
    private static volatile long lastServerConfirmChimeMs = 0L;

    /**
     * Records that the server just played a confirmation {@code PLAYER_LEVELUP} chime, allowing
     * single-tick builds (e.g. short Creative paths) to suppress a duplicate completion chime within 400ms.
     */
    public static void recordServerConfirmChime() {
        recordServerConfirmChime(System.currentTimeMillis());
    }

    public static void recordServerConfirmChime(long nowMs) {
        lastServerConfirmChimeMs = nowMs;
    }

    /**
     * Returns true if a local completion chime should be played (false when a server confirmation chime
     * fired within {@link #CONFIRM_CHIME_DEDUPE_WINDOW_MS} on the same tick).
     */
    public static boolean shouldPlayCompletionChime() {
        return shouldPlayCompletionChime(System.currentTimeMillis());
    }

    public static boolean shouldPlayCompletionChime(long nowMs) {
        return (nowMs - lastServerConfirmChimeMs) >= CONFIRM_CHIME_DEDUPE_WINDOW_MS;
    }

    /**
     * Returns true if a temporary event or command notification is currently active.
     */
    public static boolean isTemporaryNotificationActive() {
        return System.currentTimeMillis() < notificationExpiryTime;
    }

    /**
     * Triggers a temporary notification lockout window for the specified duration in milliseconds.
     */
    public static void setNotificationExpiry(long durationMs) {
        notificationExpiryTime = System.currentTimeMillis() + durationMs;
    }

    public static boolean isActionBarFeedbackEnabled() {
        return PaveletConfig.getInstance().showActionBarFeedback;
    }

    public static void showActionBar(Player player, Component message) {
        if (player == null || message == null || !isActionBarFeedbackEnabled()) {
            return;
        }
        setNotificationExpiry(TEMPORARY_NOTIFICATION_DURATION_MS);
        if (player.level() != null && player.level().isClientSide()) {
            try {
                net.minecraft.client.Minecraft.getInstance().gui.hud.setOverlayMessage(message, false);
            } catch (Throwable ignored) {
                player.sendSystemMessage(message);
            }
        } else if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            serverPlayer.sendSystemMessage(message, true);
        } else {
            player.sendSystemMessage(message);
        }
    }

    private static void playFeedbackSound(Player player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (player == null || player.level() == null || sound == null) {
            return;
        }
        if (player.level().isClientSide()) {
            player.level().playLocalSound(
                    player.getX(), player.getY(), player.getZ(),
                    sound, SoundSource.PLAYERS, volume, pitch, false
            );
        } else {
            player.level().playSound(
                    player, player.getX(), player.getY(), player.getZ(),
                    sound, SoundSource.PLAYERS, volume, pitch
            );
        }
    }

    public static void playWaypointAddSound(Player player) {
        playFeedbackSound(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
    }

    public static void playWaypointUndoSound(Player player) {
        playFeedbackSound(player, SoundEvents.DISPENSER_DISPENSE, 0.7f, 1.5f);
    }

    public static void playWaypointConfirmSound(Player player) {
        playFeedbackSound(player, SoundEvents.PLAYER_LEVELUP, 0.8f, 1.0f);
    }

    public static void playErrorSound(Player player) {
        playFeedbackSound(player, SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.5f);
    }
}
