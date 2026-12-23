package com.pavelet.client.network;

import com.pavelet.client.gui.PaveletGameplayTabHelper;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.SelectPresetPayload;
import com.pavelet.network.c2s.SyncCustomPresetPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Coordinates client-side preset selection, personal preset C2S synchronization,
 * and automatic reconnect reconciliation without causing S2C/C2S echo loops.
 */
public final class ClientPresetSyncHelper {

    private static PathPreset lastSyncedPersonalPreset = null;
    private static Identifier lastKnownServerPresetId = null;

    private ClientPresetSyncHelper() {}

    public static synchronized void resetSyncState() {
        lastSyncedPersonalPreset = null;
        lastKnownServerPresetId = null;
    }

    /**
     * Merges an incoming server {@link PlayerPaveletData} packet into local client state.
     * In Visual Blueprint mode when the server disallows syncing personal presets, preserves an
     * active local personal preset across non-preset server updates (e.g. toggle, radius, bound tool),
     * while still honoring explicit server-side preset changes (e.g. {@code /pvl preset}).
     */
    public static synchronized PlayerPaveletData mergeIncomingServerPlayerData(
            Minecraft client,
            PlayerPaveletData incoming
    ) {
        if (incoming == null) {
            return null;
        }
        Identifier incomingPreset = incoming.activePreset();
        boolean serverPresetUnchanged = lastKnownServerPresetId != null
                && Objects.equals(lastKnownServerPresetId, incomingPreset);
        lastKnownServerPresetId = incomingPreset;

        if (serverPresetUnchanged
                && client != null
                && client.player != null
                && !client.isLocalServer()
                && PaveletServerState.isVisualBlueprintOnly(client.player)
                && !PaveletServerState.canSyncPersonalPresetToServer()) {
            PlayerPaveletData currentLocal = ClientInteractionHandler.getPlayerData(client.player);
            if (currentLocal != null && PathPresetManager.isPersonalLocalPreset(currentLocal.activePreset())) {
                return incoming.withPreset(currentLocal.activePreset());
            }
        }
        return incoming;
    }

    /**
     * Applies an explicit player preset selection locally and syncs the appropriate payload to the server.
     * In Visual Blueprint mode when the server disallows personal presets, personal presets stay local
     * without triggering a server-side rejection/revert.
     */
    public static synchronized void selectAndSyncPreset(Minecraft client, Identifier presetId) {
        if (presetId == null) {
            return;
        }
        BlueprintProgressTracker.reset();
        if (client != null && client.player != null) {
            PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
            ClientInteractionHandler.setPlayerData(client.player, data.withPreset(presetId));
        }
        ClientWaypointSession.getInstance().invalidateCache();

        boolean isRemote = PaveletGameplayTabHelper.isRemoteServerConnection(client);
        boolean isPersonal = isRemote && PathPresetManager.isPersonalLocalPreset(presetId);

        if (isPersonal) {
            if (PaveletServerState.canSyncPersonalPresetToServer()) {
                PathPreset preset = PathPresetManager.getClientPreset(presetId);
                if (preset != null) {
                    lastSyncedPersonalPreset = preset;
                    ClientPlayNetworking.send(new SyncCustomPresetPayload(preset));
                }
            }
            // Otherwise keep local (e.g. Visual Blueprint Mode when server disables auto-build custom presets)
            return;
        }

        lastSyncedPersonalPreset = null;
        lastKnownServerPresetId = presetId;
        if (ClientPlayNetworking.canSend(SelectPresetPayload.TYPE)) {
            ClientPlayNetworking.send(new SelectPresetPayload(presetId));
        }
    }

    /**
     * Reconciles the player's active preset after receiving server presets, config, or player data on join/reload.
     * Re-sends an active local personal preset once on reconnect, or falls back cleanly when unavailable/disallowed.
     */
    public static synchronized void reconcileActivePresetAfterServerSync(Minecraft client) {
        if (client == null || client.player == null || client.isLocalServer() || !PaveletServerState.isServerAuthoritative()) {
            return;
        }
        if (PaveletServerState.getSyncedServerConfig() == null) {
            return;
        }

        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        Identifier activeId = data != null ? data.activePreset() : null;
        if (activeId == null || PathPresetManager.isServerPreset(activeId)) {
            lastSyncedPersonalPreset = null;
            return;
        }

        if (PathPresetManager.isPersonalLocalPreset(activeId)) {
            if (PaveletServerState.canSyncPersonalPresetToServer()) {
                PathPreset personal = PathPresetManager.getClientPreset(activeId);
                if (personal != null && !Objects.equals(lastSyncedPersonalPreset, personal)) {
                    lastSyncedPersonalPreset = personal;
                    ClientPlayNetworking.send(new SyncCustomPresetPayload(personal));
                }
                return;
            }
            if (PaveletServerState.isVisualBlueprintOnly(client.player)) {
                // Allowed locally in Visual Blueprint Mode
                lastSyncedPersonalPreset = null;
                return;
            }
            // Server disallowed custom presets and player is not in Visual Blueprint Mode -> fall back cleanly
            fallbackToDefaultPreset(client, data);
            return;
        }

        if (!PathPresetManager.hasClientPreset(activeId)) {
            // Active preset ID from previous session does not exist on server or on this client's disk -> fall back
            fallbackToDefaultPreset(client, data);
        }
    }

    private static void fallbackToDefaultPreset(Minecraft client, PlayerPaveletData data) {
        Identifier fallbackId = PathPresetManager.FALLBACK_PRESET.id();
        lastSyncedPersonalPreset = null;
        lastKnownServerPresetId = fallbackId;
        if (client != null && client.player != null && data != null) {
            ClientInteractionHandler.setPlayerData(client.player, data.withPreset(fallbackId));
        }
        ClientWaypointSession.getInstance().invalidateCache();
        if (ClientPlayNetworking.canSend(SelectPresetPayload.TYPE)) {
            ClientPlayNetworking.send(new SelectPresetPayload(fallbackId));
        }
    }
}
