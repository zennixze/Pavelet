package com.pavelet;

import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPresetManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint for the Pavelet mod.
 * Initializes core registries, data attachments, payloads, and lifecycle events.
 */
public class PaveletMod implements ModInitializer {
    public static final String MOD_ID = "pavelet";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("[Pavelet] Initializing Pavelet Common Mod...");

        // Load configuration
        com.pavelet.config.PaveletConfig.load();

        // Eagerly initialize and load path presets (built-in + config directory)
        PathPresetManager.init();

        // Ensure static initialization of data attachments
        if (PlayerPaveletData.ATTACHMENT == null) {
            LOGGER.warn("[Pavelet] Failed to initialize player pavelet data attachment");
        }

        // Register network payloads
        com.pavelet.network.PaveletPayloads.registerPayloads();

        // Register data reload listener for presets
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
                Identifier.fromNamespaceAndPath(MOD_ID, "path_presets"),
                new PathPresetManager()
        );

        // Register multi-tick build queue server tick
        com.pavelet.core.generator.PathBuildQueue.registerServerTick();

        // Register interaction callbacks and C2S payload handlers
        com.pavelet.server.interaction.ServerInteractionHandler.registerInteractionHandlers();

        // Register Brigadier commands
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(
                com.pavelet.server.command.PaveletCommand::register
        );

        // Persist data across player respawn (death / returning from the End)
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            PlayerPaveletData oldData = com.pavelet.server.interaction.ServerInteractionHandler.getPlayerData(oldPlayer);
            if (PlayerPaveletData.ATTACHMENT != null && oldData != null) {
                newPlayer.setAttached(PlayerPaveletData.ATTACHMENT, oldData);
            }
        });

        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            PlayerPaveletData data = com.pavelet.server.interaction.ServerInteractionHandler.getPlayerData(newPlayer);
            com.pavelet.server.interaction.ServerInteractionHandler.syncPlayerData(newPlayer, data);

            boolean dimChanged = oldPlayer != null && newPlayer != null
                    && !oldPlayer.level().dimension().equals(newPlayer.level().dimension());
            if (dimChanged) {
                handlePlayerDimensionChange(newPlayer, oldPlayer.level());
            } else if (!alive && newPlayer != null) {
                // Same-dimension death: cancel & safely refund any active task to the live respawned player
                net.minecraft.world.level.LevelAccessor originWorld = oldPlayer != null ? oldPlayer.level() : newPlayer.level();
                boolean hadUpfrontDeductions = com.pavelet.core.generator.PathBuildQueue.getInstance()
                        .getActiveTask(newPlayer.getUUID())
                        .map(com.pavelet.core.generator.PathBuildTask::hasUpfrontDeductions)
                        .orElse(false);
                boolean cancelled = com.pavelet.core.generator.PathBuildQueue.getInstance().cancelAndRefundTask(newPlayer, originWorld);
                if (cancelled) {
                    String msg = hadUpfrontDeductions
                            ? "§7[§6Pavelet§7] §ePath construction cancelled on death. Remaining materials refunded."
                            : "§7[§6Pavelet§7] §ePath construction cancelled on death.";
                    newPlayer.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg), true);
                    com.pavelet.server.interaction.ServerInteractionHandler.clearActiveBuildVisual(newPlayer);
                    if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(newPlayer, com.pavelet.network.s2c.BuildProgressPayload.TYPE)) {
                        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(
                                newPlayer, new com.pavelet.network.s2c.BuildProgressPayload(0, 0, false, true));
                    }
                }
            }
        });

        // Cancel/refund active build tasks and clear waypoints when a player changes dimension
        net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
                (player, origin, destination) -> handlePlayerDimensionChange(player, origin)
        );

        // Sync presets, server config, player data, and waypoints when a player joins the server
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            net.minecraft.server.level.ServerPlayer player = handler.getPlayer();
            if (player != null && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(handler, com.pavelet.network.s2c.SyncPresetsPayload.TYPE)) {
                // 1. Sync all active registered presets
                sender.sendPacket(new com.pavelet.network.s2c.SyncPresetsPayload(
                        PathPresetManager.getAllPresetIds().stream()
                                .map(PathPresetManager::getPreset)
                                .filter(java.util.Objects::nonNull)
                                .toList()
                ));

                // 2. Sync authoritative server gameplay rules (with per-player custom preset permission)
                if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(handler, com.pavelet.network.s2c.SyncServerConfigPayload.TYPE)) {
                    sender.sendPacket(com.pavelet.network.s2c.SyncServerConfigPayload.fromConfig(
                            com.pavelet.config.PaveletConfig.getInstance(), player));
                }

                // 3. Sync player configuration data
                PlayerPaveletData data = com.pavelet.server.interaction.ServerInteractionHandler.getPlayerData(player);
                sender.sendPacket(com.pavelet.network.s2c.SyncPlayerDataPayload.fromData(data));

                // 4. Sync waypoint session if any
                var session = com.pavelet.server.session.ServerWaypointSession.getSession(player.getUUID());
                sender.sendPacket(new com.pavelet.network.s2c.SyncWaypointsPayload(session.getWaypoints()));

                // 5. Sync nearby teammates' active Co-Op plotting/building routes on next server tick
                server.execute(() -> com.pavelet.server.interaction.ServerCoopBroadcastHelper.syncActiveRoutesToViewer(player));
            } else if (player != null) {
                // Vanilla client joining after a prior modded session with a personal preset: revert cleanly to default
                PlayerPaveletData data = com.pavelet.server.interaction.ServerInteractionHandler.getPlayerData(player);
                if (data != null && !PathPresetManager.hasPreset(data.activePreset())) {
                    com.pavelet.server.interaction.ServerInteractionHandler.setPlayerData(
                            player, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
                }
            }
        });

        // Clean up sessions, co-op previews, history, debounce caches, and refund build tasks on disconnect
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            net.minecraft.server.level.ServerPlayer player = handler.getPlayer();
            if (player != null) {
                java.util.UUID uuid = player.getUUID();
                com.pavelet.server.interaction.ServerCoopBroadcastHelper.removeActiveBuild(uuid);
                if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                    com.pavelet.server.interaction.ServerCoopBroadcastHelper.broadcastCoopClear(player, serverLevel);
                }
                com.pavelet.core.generator.PathBuildQueue.getInstance().cancelAndRefundTask(player);
                com.pavelet.server.session.ServerWaypointSession.removeSession(uuid);
                com.pavelet.server.history.CreativePathHistoryManager.getInstance().clearHistory(uuid);
                com.pavelet.server.interaction.ServerInteractionHandler.removePlayer(uuid);
            }
        });

        // Clear all static/singleton server runtime state when stopping server (prevents cross-world leaks in SP/tests)
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            com.pavelet.core.generator.PathBuildQueue.getInstance().clear();
            com.pavelet.server.interaction.ServerCoopBroadcastHelper.clearAllActiveBuilds();
            com.pavelet.server.session.ServerWaypointSession.clearAll();
            com.pavelet.server.history.CreativePathHistoryManager.getInstance().clearAll();
            com.pavelet.server.interaction.ServerInteractionHandler.clearAllRuntimeState();
        });
    }

    private static void handlePlayerDimensionChange(
            net.minecraft.server.level.ServerPlayer player,
            net.minecraft.world.level.LevelAccessor originWorld
    ) {
        if (player == null) {
            return;
        }
        // Re-sync PlayerPaveletData to the newly instantiated LocalPlayer after ClientboundRespawnPacket
        PlayerPaveletData playerData = com.pavelet.server.interaction.ServerInteractionHandler.getPlayerData(player);
        com.pavelet.server.interaction.ServerInteractionHandler.syncPlayerData(player, playerData);

        java.util.UUID uuid = player.getUUID();
        com.pavelet.server.interaction.ServerCoopBroadcastHelper.removeActiveBuild(uuid);
        if (originWorld instanceof net.minecraft.server.level.ServerLevel originLevel) {
            com.pavelet.server.interaction.ServerCoopBroadcastHelper.broadcastCoopClear(player, originLevel);
        }
        var session = com.pavelet.server.session.ServerWaypointSession.getSession(uuid);
        if (!session.isEmpty() || session.canRedo()) {
            session.clearWaypoints();
            com.pavelet.server.interaction.ServerInteractionHandler.syncWaypoints(player, session);
        }

        // Sync active Co-Op routes in the destination dimension immediately instead of waiting for heartbeat
        if (player.level() instanceof net.minecraft.server.level.ServerLevel destLevel && destLevel.getServer() != null) {
            destLevel.getServer().execute(() ->
                    com.pavelet.server.interaction.ServerCoopBroadcastHelper.syncActiveRoutesToViewer(player));
        }

        boolean hadUpfrontDeductions = com.pavelet.core.generator.PathBuildQueue.getInstance()
                .getActiveTask(uuid)
                .map(com.pavelet.core.generator.PathBuildTask::hasUpfrontDeductions)
                .orElse(false);
        boolean cancelled = com.pavelet.core.generator.PathBuildQueue.getInstance().cancelAndRefundTask(player, originWorld);
        if (cancelled) {
            String msg = hadUpfrontDeductions
                    ? "§7[§6Pavelet§7] §ePath construction cancelled due to dimension change. Remaining materials refunded."
                    : "§7[§6Pavelet§7] §ePath construction cancelled due to dimension change.";
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg), true);
            net.minecraft.server.level.ServerLevel explicitOrigin =
                    originWorld instanceof net.minecraft.server.level.ServerLevel level ? level : null;
            com.pavelet.server.interaction.ServerInteractionHandler.clearActiveBuildVisual(player, explicitOrigin);
            if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, com.pavelet.network.s2c.BuildProgressPayload.TYPE)) {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(
                        player, new com.pavelet.network.s2c.BuildProgressPayload(0, 0, false, true));
            }
        }
    }
}
