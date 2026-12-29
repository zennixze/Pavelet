package com.pavelet;

import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.PaveletPayloads;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncPlayerDataPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.network.s2c.SyncWaypointsPayload;
import com.pavelet.server.command.PaveletCommand;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.interaction.ServerCoopBroadcastHelper;
import com.pavelet.server.interaction.ServerInteractionHandler;
import com.pavelet.server.session.ServerWaypointSession;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.LevelAccessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.UUID;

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

        PaveletConfig.load();
        PathPresetManager.init();

        if (PlayerPaveletData.ATTACHMENT == null) {
            LOGGER.warn("[Pavelet] Failed to initialize player pavelet data attachment");
        }

        PaveletPayloads.registerPayloads();

        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
                Identifier.fromNamespaceAndPath(MOD_ID, "path_presets"),
                new PathPresetManager()
        );

        PathBuildQueue.registerServerTick();
        ServerInteractionHandler.registerInteractionHandlers();
        CommandRegistrationCallback.EVENT.register(PaveletCommand::register);

        // Persist player data across respawn (death or returning from the End)
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            PlayerPaveletData oldData = ServerInteractionHandler.getPlayerData(oldPlayer);
            if (PlayerPaveletData.ATTACHMENT != null && oldData != null) {
                newPlayer.setAttached(PlayerPaveletData.ATTACHMENT, oldData);
            }
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            PlayerPaveletData data = ServerInteractionHandler.getPlayerData(newPlayer);
            ServerInteractionHandler.syncPlayerData(newPlayer, data);

            boolean dimChanged = oldPlayer != null && newPlayer != null
                    && !oldPlayer.level().dimension().equals(newPlayer.level().dimension());
            if (dimChanged) {
                handlePlayerDimensionChange(newPlayer, oldPlayer.level());
            } else if (!alive && newPlayer != null) {
                // Same-dimension death: cancel and refund any active task to the live respawned player
                LevelAccessor originWorld = oldPlayer != null ? oldPlayer.level() : newPlayer.level();
                boolean hadUpfrontDeductions = PathBuildQueue.getInstance()
                        .getActiveTask(newPlayer.getUUID())
                        .map(PathBuildTask::hasUpfrontDeductions)
                        .orElse(false);
                boolean cancelled = PathBuildQueue.getInstance().cancelAndRefundTask(newPlayer, originWorld);
                if (cancelled) {
                    newPlayer.sendSystemMessage(
                            hadUpfrontDeductions
                                    ? PaveletMessages.warn("pavelet.hud.cancelled_death_refund",
                                            "Path construction cancelled on death. Remaining materials refunded.")
                                    : PaveletMessages.warn("pavelet.hud.cancelled_death",
                                            "Path construction cancelled on death."),
                            true);
                    ServerInteractionHandler.clearActiveBuildVisual(newPlayer);
                    if (ServerPlayNetworking.canSend(newPlayer, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(newPlayer, new BuildProgressPayload(0, 0, false, true));
                    }
                }
            }
        });

        // Cancel/refund active build tasks and clear waypoints when changing dimension
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
                (player, origin, destination) -> handlePlayerDimensionChange(player, origin)
        );

        // Sync presets, server config, player data, waypoints, and Co-Op routes on join
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player != null && ServerPlayNetworking.canSend(handler, SyncPresetsPayload.TYPE)) {
                sender.sendPacket(new SyncPresetsPayload(
                        PathPresetManager.getAllPresetIds().stream()
                                .map(PathPresetManager::getPreset)
                                .filter(Objects::nonNull)
                                .toList()
                ));

                if (ServerPlayNetworking.canSend(handler, SyncServerConfigPayload.TYPE)) {
                    sender.sendPacket(SyncServerConfigPayload.fromConfig(PaveletConfig.getInstance(), player));
                }

                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                sender.sendPacket(SyncPlayerDataPayload.fromData(data));

                ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
                sender.sendPacket(new SyncWaypointsPayload(session.getWaypoints()));

                server.execute(() -> ServerCoopBroadcastHelper.syncActiveRoutesToViewer(player));
            } else if (player != null) {
                // Vanilla client joining after a prior modded session with a personal preset: revert cleanly to default
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
                if (data != null && !PathPresetManager.hasPreset(data.activePreset())) {
                    ServerInteractionHandler.setPlayerData(player, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
                }
            }
        });

        // Clean up sessions, co-op previews, history, debounce caches, and refund build tasks on disconnect
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player != null) {
                UUID uuid = player.getUUID();
                ServerCoopBroadcastHelper.removeActiveBuild(uuid);
                if (player.level() instanceof ServerLevel serverLevel) {
                    ServerCoopBroadcastHelper.broadcastCoopClear(player, serverLevel);
                }
                PathBuildQueue.getInstance().cancelAndRefundTask(player);
                ServerWaypointSession.removeSession(uuid);
                CreativePathHistoryManager.getInstance().clearHistory(uuid);
                ServerInteractionHandler.removePlayer(uuid);
            }
        });

        // Clear all static/singleton server runtime state when stopping server (prevents cross-world leaks in SP/tests)
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PathBuildQueue.getInstance().clear();
            ServerCoopBroadcastHelper.clearAllActiveBuilds();
            ServerWaypointSession.clearAll();
            CreativePathHistoryManager.getInstance().clearAll();
            ServerInteractionHandler.clearAllRuntimeState();
        });
    }

    private static void handlePlayerDimensionChange(ServerPlayer player, LevelAccessor originWorld) {
        if (player == null) {
            return;
        }
        // Re-sync PlayerPaveletData to the newly instantiated LocalPlayer after ClientboundRespawnPacket
        PlayerPaveletData playerData = ServerInteractionHandler.getPlayerData(player);
        ServerInteractionHandler.syncPlayerData(player, playerData);

        UUID uuid = player.getUUID();
        ServerCoopBroadcastHelper.removeActiveBuild(uuid);
        if (originWorld instanceof ServerLevel originLevel) {
            ServerCoopBroadcastHelper.broadcastCoopClear(player, originLevel);
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(uuid);
        if (!session.isEmpty() || session.canRedo()) {
            session.clearWaypoints();
            ServerInteractionHandler.syncWaypoints(player, session);
        }

        // Sync active Co-Op routes in the destination dimension immediately instead of waiting for heartbeat
        if (player.level() instanceof ServerLevel destLevel && destLevel.getServer() != null) {
            destLevel.getServer().execute(() -> ServerCoopBroadcastHelper.syncActiveRoutesToViewer(player));
        }

        boolean hadUpfrontDeductions = PathBuildQueue.getInstance()
                .getActiveTask(uuid)
                .map(PathBuildTask::hasUpfrontDeductions)
                .orElse(false);
        boolean cancelled = PathBuildQueue.getInstance().cancelAndRefundTask(player, originWorld);
        if (cancelled) {
            player.sendSystemMessage(
                    hadUpfrontDeductions
                            ? PaveletMessages.warn("pavelet.hud.cancelled_dimension_refund",
                                    "Path construction cancelled due to dimension change. Remaining materials refunded.")
                            : PaveletMessages.warn("pavelet.hud.cancelled_dimension",
                                    "Path construction cancelled due to dimension change."),
                    true);
            ServerLevel explicitOrigin = originWorld instanceof ServerLevel level ? level : null;
            ServerInteractionHandler.clearActiveBuildVisual(player, explicitOrigin);
            if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
            }
        }
    }
}
