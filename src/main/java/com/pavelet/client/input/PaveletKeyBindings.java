package com.pavelet.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.SelectPresetPayload;
import com.pavelet.network.c2s.ToggleModePayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Manages client keybindings and modifier keys for Pavelet tool controls.
 */
public final class PaveletKeyBindings {

    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("pavelet", "general")
    );

    public static KeyMapping KEY_MODIFIER_RADIUS;
    public static KeyMapping KEY_CYCLE_PRESET_NEXT;
    public static KeyMapping KEY_CYCLE_PRESET_PREV;
    public static KeyMapping KEY_RADIUS_INCREASE;
    public static KeyMapping KEY_RADIUS_DECREASE;
    public static KeyMapping KEY_TOGGLE_PAVELET;
    public static KeyMapping KEY_UNDO_WAYPOINT;
    public static KeyMapping KEY_REDO_WAYPOINT;
    public static KeyMapping KEY_CLEAR_WAYPOINTS;

    private static boolean initialized = false;

    private PaveletKeyBindings() {
        // Utility class
    }

    /**
     * Registers all Pavelet key mappings to the Fabric key mapping registry.
     */
    public static synchronized void register() {
        if (initialized) {
            return;
        }
        initialized = true;

        KEY_MODIFIER_RADIUS = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.pavelet.modifier_radius",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            CATEGORY
        ));

        KEY_CYCLE_PRESET_NEXT = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.cycle_preset_next",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_CYCLE_PRESET_PREV = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.cycle_preset_prev",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_RADIUS_INCREASE = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.radius_increase",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_RADIUS_DECREASE = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.radius_decrease",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_TOGGLE_PAVELET = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.toggle_pavelet",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_UNDO_WAYPOINT = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.undo_waypoint",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_REDO_WAYPOINT = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.redo_waypoint",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        KEY_CLEAR_WAYPOINTS = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.clear_waypoints",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(PaveletKeyBindings::onClientTick);
    }

    private static void onClientTick(Minecraft client) {
        if (client.player == null || client.player.isSpectator()) {
            return;
        }

        while (KEY_CYCLE_PRESET_NEXT != null && KEY_CYCLE_PRESET_NEXT.consumeClick()) {
            if (ClientInteractionHandler.canUseClientInteraction(client.player)) {
                cyclePreset(client, 1);
            }
        }

        while (KEY_CYCLE_PRESET_PREV != null && KEY_CYCLE_PRESET_PREV.consumeClick()) {
            if (ClientInteractionHandler.canUseClientInteraction(client.player)) {
                cyclePreset(client, -1);
            }
        }

        while (KEY_RADIUS_INCREASE != null && KEY_RADIUS_INCREASE.consumeClick()) {
            if (ClientInteractionHandler.canUseClientInteraction(client.player)) {
                adjustRadius(client, 1);
            }
        }

        while (KEY_RADIUS_DECREASE != null && KEY_RADIUS_DECREASE.consumeClick()) {
            if (ClientInteractionHandler.canUseClientInteraction(client.player)) {
                adjustRadius(client, -1);
            }
        }

        while (KEY_TOGGLE_PAVELET != null && KEY_TOGGLE_PAVELET.consumeClick()) {
            if (ClientInteractionHandler.toggleModeLocal(client.player)
                    && ClientPlayNetworking.canSend(ToggleModePayload.TYPE)) {
                ClientPlayNetworking.send(new ToggleModePayload());
            }
        }

        while (KEY_UNDO_WAYPOINT != null && KEY_UNDO_WAYPOINT.consumeClick()) {
            if (!ClientInteractionHandler.canUseClientInteraction(client.player)) {
                continue;
            }
            if (PaveletServerState.isVisualBlueprintOnly(client.player) && PaveletServerState.isStencilLocked()) {
                PaveletHudOverlay.showActionBar(client.player, Component.literal("§e[Pavelet Blueprint] Stencil is locked — Shift+RMB to unlock."));
                continue;
            }
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            var undone = session.undoWaypoint();
            if (undone.isPresent()) {
                if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
                    ClientPlayNetworking.send(WaypointActionPayload.undo());
                }
                PaveletHudOverlay.showWaypointUndo(client.player, undone.get(), session.size());
            }
        }

        while (KEY_REDO_WAYPOINT != null && KEY_REDO_WAYPOINT.consumeClick()) {
            if (!ClientInteractionHandler.canUseClientInteraction(client.player)) {
                continue;
            }
            if (PaveletServerState.isVisualBlueprintOnly(client.player) && PaveletServerState.isStencilLocked()) {
                PaveletHudOverlay.showActionBar(client.player, Component.literal("§e[Pavelet Blueprint] Stencil is locked — Shift+RMB to unlock."));
                continue;
            }
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            var redone = session.redoWaypoint();
            if (redone.isPresent()) {
                if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
                    ClientPlayNetworking.send(WaypointActionPayload.redo());
                }
                PaveletHudOverlay.showWaypointAdded(client.player, redone.get(), session.size());
            }
        }

        while (KEY_CLEAR_WAYPOINTS != null && KEY_CLEAR_WAYPOINTS.consumeClick()) {
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            int cleared = session.size();
            session.clear();
            PaveletServerState.setStencilLocked(false);
            if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
                ClientPlayNetworking.send(WaypointActionPayload.clear());
            }
            if (cleared > 0) {
                PaveletHudOverlay.showActionBar(client.player, PaveletHudOverlay.getWaypointClearedMessage(cleared));
            }
        }
    }

    private static void cyclePreset(Minecraft client, int direction) {
        List<Identifier> presets = PathPresetManager.getAllPresetIds();
        if (presets.isEmpty() || client.player == null) {
            return;
        }
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        Identifier current = data.activePreset();
        Identifier next = ScrollInputHandler.getNextPreset(current, presets, direction);

        ClientInteractionHandler.setPlayerData(client.player, data.withPreset(next));
        com.pavelet.client.session.BlueprintProgressTracker.reset();
        PathPreset preset = PathPresetManager.getPreset(next);
        String name = PaveletHudOverlay.resolvePresetDisplayName(preset, next);
        PaveletHudOverlay.showPresetSelected(client.player, next, name);

        if (ClientPlayNetworking.canSend(SelectPresetPayload.TYPE)) {
            ClientPlayNetworking.send(new SelectPresetPayload(next));
        }
    }

    private static void adjustRadius(Minecraft client, int direction) {
        if (client.player == null) {
            return;
        }
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        int newRadius = ScrollInputHandler.getAdjustedRadius(data.radiusOverride(), direction);

        ClientInteractionHandler.setPlayerData(client.player, data.withRadius(newRadius));
        com.pavelet.client.session.BlueprintProgressTracker.reset();
        PaveletHudOverlay.showRadiusChanged(client.player, newRadius);

        if (ClientPlayNetworking.canSend(AdjustRadiusPayload.TYPE)) {
            ClientPlayNetworking.send(new AdjustRadiusPayload(newRadius));
        }
    }
}
