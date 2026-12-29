package com.pavelet.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.ClientPresetSyncHelper;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.ToggleModePayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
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
    public static KeyMapping KEY_OPEN_MENU;

    private static boolean initialized = false;
    private static volatile boolean pendingOpenMenu = false;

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

        KEY_OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.pavelet.open_menu",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(PaveletKeyBindings::onClientTick);
    }

    /**
     * Schedules opening {@link PaveletPresetScreen} on the next client tick
     * so chat-invoked commands (/pvl menu) do not get immediately closed by ChatScreen teardown.
     */
    public static void requestOpenMenu() {
        pendingOpenMenu = true;
    }

    /**
     * Clears any queued menu-open request (e.g. on world join/disconnect) so it never triggers unexpectedly.
     */
    public static void clearPendingOpenMenu() {
        pendingOpenMenu = false;
    }

    /**
     * Returns the display label of the currently bound Open Menu key (e.g. "K"), or null if unbound.
     */
    public static String getOpenMenuKeyLabel() {
        if (KEY_OPEN_MENU == null || KEY_OPEN_MENU.isUnbound()) {
            return null;
        }
        try {
            String label = KEY_OPEN_MENU.getTranslatedKeyMessage().getString();
            return (label != null && !label.isBlank()) ? label : null;
        } catch (Throwable ignored) {
            // Fallback when key translation tables are not initialized (e.g. unit tests)
            return "K";
        }
    }

    private static void onClientTick(Minecraft client) {
        if (client == null || client.player == null || client.level == null) {
            pendingOpenMenu = false;
            return;
        }
        if (pendingOpenMenu && client.gui != null
                && (client.gui.screen() == null || client.gui.screen() instanceof ChatScreen)) {
            pendingOpenMenu = false;
            client.gui.setScreen(new PaveletPresetScreen(null));
            return;
        }

        // Open Menu keybind works in all gamemodes (including Spectator) since viewing/changing settings is read-only to the world
        while (KEY_OPEN_MENU != null && KEY_OPEN_MENU.consumeClick()) {
            if (client.gui != null && client.gui.screen() == null) {
                client.gui.setScreen(new PaveletPresetScreen(null));
                return;
            }
        }

        if (client.player.isSpectator()) {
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
                PaveletHudOverlay.showActionBar(client.player, PaveletMessages.blueprintWarn(
                        "pavelet.blueprint.stencil_locked_unlock",
                        "Stencil is locked. Shift+RMB to unlock."));
                continue;
            }
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            var undone = session.undoWaypoint();
            ClientInteractionHandler.resetPendingBuildConfirm();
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
                PaveletHudOverlay.showActionBar(client.player, PaveletMessages.blueprintWarn(
                        "pavelet.blueprint.stencil_locked_unlock",
                        "Stencil is locked. Shift+RMB to unlock."));
                continue;
            }
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            var redone = session.redoWaypoint();
            ClientInteractionHandler.resetPendingBuildConfirm();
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
            ClientInteractionHandler.resetPendingBuildConfirm();
            if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
                ClientPlayNetworking.send(WaypointActionPayload.clear());
            }
            if (cleared > 0) {
                PaveletHudOverlay.showActionBar(client.player, PaveletHudOverlay.getWaypointClearedMessage(cleared));
            }
        }
    }

    private static void cyclePreset(Minecraft client, int direction) {
        List<Identifier> presets = PathPresetManager.getAvailablePresetIds(
                PaveletServerState.canUsePersonalPresets(client));
        if (presets.isEmpty() || client.player == null) {
            return;
        }
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        Identifier current = data.activePreset();
        Identifier next = ScrollInputHandler.getNextPreset(current, presets, direction);

        PathPreset preset = PathPresetManager.getClientPreset(next);
        String name = PaveletHudOverlay.resolvePresetDisplayName(preset, next);
        PaveletHudOverlay.showPresetSelected(client.player, next, name);
        ClientPresetSyncHelper.selectAndSyncPreset(client, next);
        ClientInteractionHandler.resetPendingBuildConfirm();
    }

    private static void adjustRadius(Minecraft client, int direction) {
        if (client.player == null) {
            return;
        }
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        int newRadius = ScrollInputHandler.getAdjustedRadius(data.radiusOverride(), direction);

        ClientInteractionHandler.setPlayerData(client.player, data.withRadius(newRadius));
        BlueprintProgressTracker.reset();
        ClientInteractionHandler.resetPendingBuildConfirm();
        PaveletHudOverlay.showRadiusChanged(client.player, newRadius);

        if (ClientPlayNetworking.canSend(AdjustRadiusPayload.TYPE)) {
            ClientPlayNetworking.send(new AdjustRadiusPayload(newRadius));
        }
    }
}
