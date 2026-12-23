package com.pavelet.client.input;

import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.SelectPresetPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Handles mouse wheel scroll events for modifier-driven preset cycling and radius adjustment.
 */
public final class ScrollInputHandler {

    /**
     * Callback interface for sending network packets from scroll actions.
     */
    public interface NetworkActionCallback {
        void onSelectPreset(Identifier presetId);
        void onAdjustRadius(int radius);
    }

    private ScrollInputHandler() {
        // Utility class
    }

    /**
     * Intercepts mouse wheel scroll from MouseHandler mixin.
     *
     * @param verticalScroll vertical scroll delta
     * @return true if the event was consumed by Pavelet; false otherwise
     */
    public static boolean handleMouseScroll(double verticalScroll) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !com.pavelet.client.interaction.ClientInteractionHandler.canUseClientInteraction(client.player)) {
            return false;
        }

        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        if (!config.interceptMouseScroll) {
            return false;
        }
        if (config.invertScrollDirection) {
            verticalScroll = -verticalScroll;
        }

        boolean screenOpen = client.gui != null && (client.gui.screen() != null || client.gui.overlay() != null);
        boolean shiftDown = client.hasShiftDown();
        boolean radiusModifier = PaveletKeyBindings.KEY_MODIFIER_RADIUS != null && PaveletKeyBindings.KEY_MODIFIER_RADIUS.isDown();
        boolean holdingTool = isHoldingPathTool(client.player);

        PlayerPaveletData data = com.pavelet.client.interaction.ClientInteractionHandler.getPlayerData(client.player);
        int currentRadius = data.radiusOverride();
        Identifier currentPreset = data.activePreset();
        List<Identifier> availablePresets = PathPresetManager.getAllPresetIds();

        NetworkActionCallback callback = new NetworkActionCallback() {
            @Override
            public void onSelectPreset(Identifier presetId) {
                PlayerPaveletData current = com.pavelet.client.interaction.ClientInteractionHandler.getPlayerData(client.player);
                com.pavelet.client.interaction.ClientInteractionHandler.setPlayerData(client.player, current.withPreset(presetId));
                com.pavelet.client.session.BlueprintProgressTracker.reset();
                PathPreset preset = PathPresetManager.getPreset(presetId);
                String name = com.pavelet.client.hud.PaveletHudOverlay.resolvePresetDisplayName(preset, presetId);
                com.pavelet.client.hud.PaveletHudOverlay.showPresetSelected(client.player, presetId, name);

                if (ClientPlayNetworking.canSend(SelectPresetPayload.TYPE)) {
                    ClientPlayNetworking.send(new SelectPresetPayload(presetId));
                }
            }

            @Override
            public void onAdjustRadius(int radius) {
                PlayerPaveletData current = com.pavelet.client.interaction.ClientInteractionHandler.getPlayerData(client.player);
                com.pavelet.client.interaction.ClientInteractionHandler.setPlayerData(client.player, current.withRadius(radius));
                com.pavelet.client.session.BlueprintProgressTracker.reset();
                com.pavelet.client.hud.PaveletHudOverlay.showRadiusChanged(client.player, radius);

                if (ClientPlayNetworking.canSend(AdjustRadiusPayload.TYPE)) {
                    ClientPlayNetworking.send(new AdjustRadiusPayload(radius));
                }
            }
        };

        return handleScroll(
                verticalScroll,
                shiftDown,
                radiusModifier,
                holdingTool,
                screenOpen,
                currentRadius,
                currentPreset,
                availablePresets,
                callback
        );
    }

    /**
     * Pure logical scroll handler decoupled from Minecraft client static runtime for unit testing.
     */
    public static boolean handleScroll(
            double verticalScroll,
            boolean hasShiftDown,
            boolean isRadiusModifierPressed,
            boolean isHoldingPathTool,
            boolean isScreenOpen,
            int currentRadius,
            Identifier currentPreset,
            List<Identifier> availablePresets,
            NetworkActionCallback callback
    ) {
        if (isScreenOpen || !isHoldingPathTool || Math.abs(verticalScroll) < 0.01) {
            return false;
        }

        int direction = verticalScroll > 0 ? 1 : -1;

        if (hasShiftDown) {
            Identifier nextPreset = getNextPreset(currentPreset, availablePresets, direction);
            if (callback != null) {
                callback.onSelectPreset(nextPreset);
            }
            return true;
        }

        if (isRadiusModifierPressed) {
            int newRadius = getAdjustedRadius(currentRadius, direction);
            if (callback != null) {
                callback.onAdjustRadius(newRadius);
            }
            return true;
        }

        return false;
    }

    /**
     * Cycles to the next or previous preset ID in the available presets list.
     */
    public static Identifier getNextPreset(Identifier current, List<Identifier> presets, int direction) {
        if (presets == null || presets.isEmpty()) {
            return current;
        }

        int index = presets.indexOf(current);
        if (index == -1) {
            return presets.get(0);
        }

        int nextIndex = (index + direction) % presets.size();
        if (nextIndex < 0) {
            nextIndex += presets.size();
        }
        return presets.get(nextIndex);
    }

    /**
     * Increments or decrements radius, clamped within [MIN_RADIUS, MAX_RADIUS].
     */
    public static int getAdjustedRadius(int current, int direction) {
        return Math.clamp(current + direction, PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS);
    }

    /**
     * Checks if the player is currently holding a valid Pavelet path tool.
     */
    public static boolean isHoldingPathTool(Player player) {
        if (player == null) {
            return false;
        }

        ItemStack mainHand = player.getMainHandItem();
        if (mainHand.isEmpty()) {
            return false;
        }

        PlayerPaveletData data = com.pavelet.client.interaction.ClientInteractionHandler.getPlayerData(player);
        return com.pavelet.client.interaction.ClientInteractionHandler.isPaveletActive(mainHand, data);
    }
}
