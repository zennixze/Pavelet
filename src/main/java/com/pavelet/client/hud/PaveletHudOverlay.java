package com.pavelet.client.hud;

import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Manages client Action Bar HUD overlay notifications and audio cue feedback.
 */
@Environment(EnvType.CLIENT)
public final class PaveletHudOverlay {

    private static final Component TOGGLE_ON_MSG = PaveletMessages.success("pavelet.hud.toggle_on", "Enabled");
    private static final Component TOGGLE_OFF_MSG = PaveletMessages.prefixed("pavelet.hud.toggle_off", "Disabled", ChatFormatting.RED);
    private static final Component[] RADIUS_MSG_CACHE = new Component[6];

    private PaveletHudOverlay() {}

    static {
        for (int r = 1; r <= 5; r++) {
            RADIUS_MSG_CACHE[r] = PaveletMessages.prefixed(
                    "pavelet.hud.radius_changed", "Radius: %s", ChatFormatting.GRAY,
                    PaveletMessages.styled(String.valueOf(r), ChatFormatting.YELLOW));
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
                if (Language.getInstance().has(key)) {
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
        return PaveletMessages.prefixed("pavelet.hud.preset_selected", "Preset: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(name, ChatFormatting.YELLOW));
    }

    public static Component getRadiusChangedMessage(int radius) {
        if (radius >= 1 && radius <= 5) {
            return RADIUS_MSG_CACHE[radius];
        }
        return PaveletMessages.prefixed("pavelet.hud.radius_changed", "Radius: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(String.valueOf(radius), ChatFormatting.YELLOW));
    }

    public static Component getMissingMaterialsMessage(String materialName, int count) {
        return PaveletMessages.prefixed("pavelet.hud.missing_materials", "Missing materials: %s x%s",
                ChatFormatting.RED, materialName != null ? materialName : "items", count);
    }

    public static Component getWaypointAddedMessage(BlockPos pos, int totalWaypoints) {
        String coord = pos != null ? pos.toShortString() : "unknown";
        return PaveletMessages.prefixed("pavelet.hud.waypoint_added", "Waypoint #%s added at %s",
                ChatFormatting.GRAY, totalWaypoints, coord);
    }

    public static Component getWaypointUndoMessage(BlockPos pos, int remainingWaypoints) {
        String coord = pos != null ? pos.toShortString() : "unknown";
        return PaveletMessages.prefixed("pavelet.hud.waypoint_undo", "Undid waypoint at %s (%s remaining)",
                ChatFormatting.GRAY, coord, remainingWaypoints);
    }

    public static Component getWaypointClearedMessage(int clearedCount) {
        return PaveletMessages.prefixed("pavelet.hud.waypoint_cleared", "Cleared %s waypoints",
                ChatFormatting.GRAY, clearedCount);
    }

    public static Component getWaypointConfirmedMessage(int totalWaypoints) {
        return PaveletMessages.prefixed("pavelet.hud.waypoint_confirmed", "Path construction confirmed (%s waypoints)",
                ChatFormatting.GRAY, totalWaypoints);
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
                ClientCompat.setOverlayMessage(Minecraft.getInstance(), message, false);
            } catch (Throwable ignored) {
                // Fallback when invoked outside client HUD bootstrap (e.g. unit tests)
                player.sendSystemMessage(message);
            }
        } else if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendSystemMessage(message, true);
        } else {
            player.sendSystemMessage(message);
        }
    }

    private static void playFeedbackSound(Player player, SoundEvent sound, float volume, float pitch) {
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
