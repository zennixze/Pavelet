package com.pavelet.client;

import com.pavelet.client.command.PaveletClientCommand;
import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.hud.PaveletTooltipHandler;
import com.pavelet.client.input.PaveletKeyBindings;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.ClientPresetSyncHelper;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.render.PaveletWorldRenderer;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import com.pavelet.network.s2c.SyncPlayerDataPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.network.s2c.SyncWaypointsPayload;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ServerboundPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint for the Pavelet mod.
 * Initializes client-side renderers, keybindings, HUD overlays, lifecycle reset hooks, and network receivers.
 */
public class PaveletClientMod implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("pavelet-client");
    private static ResourceKey<Level> lastClientDimension = null;

    @Override
    public void onInitializeClient() {
        LOGGER.info("[Pavelet] Initializing Pavelet Client Mod...");

        // Register keybindings
        PaveletKeyBindings.register();

        // Register vector lines and wireframe renderer
        PaveletWorldRenderer.register();

        // Register contextual HUD overlay
        PaveletContextualHud.register();

        // Register client interaction handler
        ClientInteractionHandler.register();

        // Register client commands (/pvl menu, /pvl help, and vanilla-server Blueprint fallbacks)
        PaveletClientCommand.register();

        // Register subtle bound-tool onboarding tooltip
        PaveletTooltipHandler.register();

        // Register client S2C payload receivers
        registerClientReceivers();

        // Refresh capability dynamically on proxy backend switches (e.g. Velocity/BungeeCord)
        ServerboundPlayChannelEvents.REGISTER.register((handler, sender, client, channels) ->
                client.execute(PaveletClientMod::handleChannelCapabilityChange));
        ServerboundPlayChannelEvents.UNREGISTER.register((handler, sender, client, channels) ->
                client.execute(PaveletClientMod::handleChannelCapabilityChange));

        // Detect client-side dimension changes and gamemode/Visual Blueprint transitions
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null) {
                lastClientDimension = null;
                return;
            }
            ResourceKey<Level> currentDim = client.level.dimension();
            if (lastClientDimension != null && !lastClientDimension.equals(currentDim)) {
                ClientWaypointSession.getInstance().clear();
                ClientActiveBuildState.getInstance().clear();
                PaveletServerState.setStencilLocked(false);
                PaveletWorldRenderer.clearCoopSessions();
                PaveletContextualHud.reset();
                ClientInteractionHandler.resetPendingBuildConfirm();
            }
            lastClientDimension = currentDim;

            // If player leaves Visual Blueprint mode (e.g. Survival -> Creative) while on a remote server,
            // unlock any local stencil and reconcile disallowed local personal presets immediately so
            // holograms and server auto-build never desync.
            if (client.player != null && !client.isLocalServer() && PaveletServerState.isServerAuthoritative()) {
                boolean visualOnly = PaveletServerState.isVisualBlueprintOnly(client.player);
                if (!visualOnly && PaveletServerState.isStencilLocked()) {
                    PaveletServerState.setStencilLocked(false);
                    ClientWaypointSession.getInstance().forceInvalidateCache();
                }
                if (!PaveletServerState.canUsePersonalPresets(client)) {
                    var currentData = ClientInteractionHandler.getPlayerData(client.player);
                    if (currentData != null && PathPresetManager.isPersonalLocalPreset(currentData.activePreset())) {
                        ClientPresetSyncHelper.reconcileActivePresetAfterServerSync(client);
                    }
                }
            }
        });

        // Track server capability state and clean up waypoint session on join / disconnect
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            lastClientDimension = null;
            ClientPresetSyncHelper.resetSyncState();
            PaveletServerState.clearSyncedServerConfig();
            PaveletServerState.refreshServerCapability();
            PaveletServerState.setStencilLocked(false);
            ClientWaypointSession.getInstance().clear();
            ClientActiveBuildState.getInstance().clear();
            PaveletWorldRenderer.clearCoopSessions();
            PaveletContextualHud.reset();
            ClientInteractionHandler.resetClientData();
            PaveletKeyBindings.clearPendingOpenMenu();
            refreshClientCommandTreeSafely();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            lastClientDimension = null;
            ClientPresetSyncHelper.resetSyncState();
            PaveletServerState.clearSyncedServerConfig();
            PaveletServerState.setMode(PaveletServerState.Mode.FULL_SERVER);
            PaveletServerState.setStencilLocked(false);
            ClientWaypointSession.getInstance().clear();
            ClientActiveBuildState.getInstance().clear();
            PaveletWorldRenderer.clearCoopSessions();
            PaveletContextualHud.reset();
            ClientInteractionHandler.resetClientData();
            PaveletKeyBindings.clearPendingOpenMenu();
            // Restore local presets so remote server presets never leak into singleplayer/other servers
            PathPresetManager.init();
        });

        LOGGER.info("[Pavelet] Pavelet Client Mod initialized successfully.");
    }

    private static void handleChannelCapabilityChange() {
        PaveletServerState.Mode previousMode = PaveletServerState.getCurrentMode();
        PaveletServerState.refreshServerCapability();
        PaveletServerState.Mode newMode = PaveletServerState.getCurrentMode();
        if (previousMode != newMode) {
            ClientPresetSyncHelper.resetSyncState();
            PaveletServerState.setStencilLocked(false);
            ClientWaypointSession.getInstance().clear();
            ClientActiveBuildState.getInstance().clear();
            PaveletWorldRenderer.clearCoopSessions();
            PaveletContextualHud.reset();
            if (newMode == PaveletServerState.Mode.BLUEPRINT_MODE) {
                PaveletServerState.clearSyncedServerConfig();
                PathPresetManager.init();
            }
            ClientInteractionHandler.resetPendingBuildConfirm();
            refreshClientCommandTreeSafely();
        }
    }

    private static void refreshClientCommandTreeSafely() {
        try {
            ClientCommands.refreshCommandCompletions();
        } catch (Throwable ignored) {
            // Network listener may not be initialized yet (e.g. during early join or unit tests)
        }
    }

    private void registerClientReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(BuildProgressPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                PaveletContextualHud.updateBuildProgress(payload.placedCount(), payload.totalCount(), payload.complete(), payload.cancelled());
                if (payload.complete() || payload.cancelled()) {
                    ClientActiveBuildState.getInstance().clear();
                }
                if (payload.complete() && !payload.cancelled()) {
                    PaveletHudOverlay.showActionBar(context.client().player,
                            PaveletMessages.prefixed(
                                    "pavelet.hud.path_completed",
                                    "✔ Path Completed! (%s blocks)",
                                    ChatFormatting.GREEN,
                                    payload.totalCount()));
                    if (PaveletHudOverlay.shouldPlayCompletionChime()) {
                        PaveletHudOverlay.playWaypointConfirmSound(context.client().player);
                    }
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncActiveBuildPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                ClientActiveBuildState.getInstance().update(payload);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncPresetsPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                LOGGER.info("[Pavelet] Received {} synced presets from server", payload.presets().size());
                if (!context.client().isLocalServer()) {
                    PathPresetManager.mergeServerAndLocalPresets(payload.presets());
                }
                ClientWaypointSession.getInstance().invalidateCache();
                ClientActiveBuildState.getInstance().invalidateCache();
                ClientPresetSyncHelper.reconcileActivePresetAfterServerSync(context.client());
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncServerConfigPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                PaveletServerState.setSyncedServerConfig(payload);
                if (payload.allowSurvivalAutoBuild() && !PaveletServerState.isBlueprintMode()) {
                    PaveletServerState.setStencilLocked(false);
                }
                ClientWaypointSession.getInstance().invalidateCache();
                ClientActiveBuildState.getInstance().invalidateCache();
                ClientPresetSyncHelper.reconcileActivePresetAfterServerSync(context.client());
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncPlayerDataPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                var previous = ClientInteractionHandler.getPlayerData(context.client().player);
                var merged = ClientPresetSyncHelper.mergeIncomingServerPlayerData(context.client(), payload.toData());
                ClientInteractionHandler.setPlayerData(context.client().player, merged);
                if (previous != null && merged != null
                        && (!previous.activePreset().equals(merged.activePreset())
                        || previous.radiusOverride() != merged.radiusOverride()
                        || previous.enabled() != merged.enabled())) {
                    ClientInteractionHandler.resetPendingBuildConfirm();
                }
                ClientPresetSyncHelper.reconcileActivePresetAfterServerSync(context.client());
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncWaypointsPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                ClientWaypointSession.getInstance().setWaypoints(payload.waypoints());
                ClientInteractionHandler.resetPendingBuildConfirm();
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(SyncCoopWaypointsPayload.TYPE, (payload, context) -> {
            context.client().execute(() -> {
                if (payload.clear() || payload.waypoints().isEmpty()) {
                    PaveletWorldRenderer.removeCoopSession(payload.builderId());
                } else {
                    PaveletWorldRenderer.updateCoopSession(payload);
                }
            });
        });
    }
}
