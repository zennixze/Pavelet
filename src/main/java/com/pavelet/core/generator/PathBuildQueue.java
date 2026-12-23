package com.pavelet.core.generator;

import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.server.interaction.ServerCoopBroadcastHelper;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import com.pavelet.server.interaction.ServerInteractionHandler;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Multi-tick task scheduler executing queued path construction tasks within a configured per-tick block budget.
 */
public class PathBuildQueue {

    public static final int DEFAULT_BATCH_BUDGET = 50;
    private static final int PROGRESS_HEARTBEAT_TICKS = 20;
    private static final int PAUSE_NOTIFY_INTERVAL_TICKS = 40;

    private record ProgressPacketState(int placed, int total, long sentTick) {}

    private static final PathBuildQueue INSTANCE = new PathBuildQueue();

    private final Map<UUID, PathBuildTask> activeTasks = new ConcurrentHashMap<>();
    private final Map<UUID, ProgressPacketState> lastSentProgress = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastPauseNotifyTick = new ConcurrentHashMap<>();
    private int batchBudget = DEFAULT_BATCH_BUDGET;
    private long serverTickCounter = 0L;

    public static PathBuildQueue getInstance() {
        return INSTANCE;
    }

    /**
     * Registers the end-of-server-tick listener with Fabric Lifecycle Events.
     */
    public static void registerServerTick() {
        ServerTickEvents.END_SERVER_TICK.register(server -> INSTANCE.tick(server));
    }

    /**
     * Enqueues a new path construction task for a player, cancelling any existing task for that player
     * and refunding unplaced materials if player and world are provided.
     *
     * @param task   the path build task to queue
     * @param player the player initiating the build
     * @param world  the world level accessor
     */
    public void queueTask(PathBuildTask task, ServerPlayer player, LevelAccessor world) {
        Objects.requireNonNull(task, "task must not be null");
        lastSentProgress.remove(task.getPlayerId());
        lastPauseNotifyTick.remove(task.getPlayerId());
        PathBuildTask prev = activeTasks.put(task.getPlayerId(), task);
        if (prev != null && !prev.isComplete()) {
            if (player != null && world != null) {
                prev.cancel(player, resolveOriginWorld(prev, world));
            } else {
                prev.cancel();
            }
        }
    }

    /**
     * Enqueues a new path construction task for a player, cancelling any existing task for that player.
     *
     * @param task the path build task to queue
     */
    public void queueTask(PathBuildTask task) {
        queueTask(task, null, null);
    }

    /**
     * Cancels and removes the active task for the given player UUID.
     *
     * @param playerId player UUID
     * @return true if a task was found and cancelled; false otherwise
     */
    public boolean cancelTask(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PathBuildTask task = activeTasks.remove(playerId);
        lastSentProgress.remove(playerId);
        lastPauseNotifyTick.remove(playerId);
        if (task != null) {
            task.cancel();
            return true;
        }
        return false;
    }

    public boolean cancelAndRefundTask(ServerPlayer player) {
        return cancelAndRefundTask(player, null);
    }

    /**
     * Cancels and removes the active task for the player without issuing a material refund
     * (used by atomic Two-Step Override escrow transfers where net surplus is refunded separately).
     * Still commits any partial Creative history cleanly.
     */
    public boolean cancelTaskForEscrowOverride(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PathBuildTask task = activeTasks.remove(playerId);
        lastSentProgress.remove(playerId);
        lastPauseNotifyTick.remove(playerId);
        if (task != null) {
            task.cancel();
            return true;
        }
        return false;
    }

    public boolean cancelAndRefundTask(ServerPlayer player, LevelAccessor explicitOriginWorld) {
        if (player == null) {
            return false;
        }
        PathBuildTask task = activeTasks.remove(player.getUUID());
        lastSentProgress.remove(player.getUUID());
        lastPauseNotifyTick.remove(player.getUUID());
        if (task != null) {
            LevelAccessor refundWorld = explicitOriginWorld != null
                    ? explicitOriginWorld
                    : (player.level() instanceof ServerLevel serverLevel
                            ? resolveOriginWorld(task, serverLevel)
                            : null);
            if (refundWorld != null) {
                task.cancel(player, refundWorld);
            } else {
                task.cancel();
            }
            return true;
        }
        return false;
    }

    private static LevelAccessor resolveOriginWorld(PathBuildTask task, LevelAccessor fallbackWorld) {
        if (task != null && task.getDimension() != null && fallbackWorld instanceof ServerLevel sl) {
            if (!task.getDimension().equals(sl.dimension()) && sl.getServer() != null) {
                ServerLevel originLevel = sl.getServer().getLevel(task.getDimension());
                if (originLevel != null) {
                    return originLevel;
                }
            }
        }
        return fallbackWorld;
    }

    /**
     * Checks if the given player currently has an incomplete active task.
     *
     * @param playerId player UUID
     * @return true if an active task exists
     */
    public boolean hasActiveTask(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        PathBuildTask task = activeTasks.get(playerId);
        return task != null && !task.isComplete();
    }

    /**
     * Retrieves the active task for a player if present.
     *
     * @param playerId player UUID
     * @return Optional containing active PathBuildTask
     */
    public Optional<PathBuildTask> getActiveTask(UUID playerId) {
        return Optional.ofNullable(playerId != null ? activeTasks.get(playerId) : null);
    }

    /**
     * Clears and cancels all currently active tasks in the queue.
     */
    public void clear() {
        for (PathBuildTask task : activeTasks.values()) {
            task.cancel();
        }
        activeTasks.clear();
        lastSentProgress.clear();
        lastPauseNotifyTick.clear();
    }

    /**
     * Returns the number of currently tracked tasks.
     */
    public int getActiveTaskCount() {
        return activeTasks.size();
    }

    /**
     * Processes active tasks against a generic level accessor and container/tool lookup functions.
     */
    public void tick(LevelAccessor world, Function<UUID, Container> containerLookup, Function<UUID, ItemStack> toolLookup, int budget) {
        if (activeTasks.isEmpty() || world == null) {
            return;
        }

        Iterator<Map.Entry<UUID, PathBuildTask>> it = activeTasks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PathBuildTask> entry = it.next();
            UUID playerId = entry.getKey();
            PathBuildTask task = entry.getValue();

            if (task.isComplete()) {
                it.remove();
                continue;
            }

            Container container = containerLookup != null ? containerLookup.apply(playerId) : null;
            ItemStack tool = toolLookup != null ? toolLookup.apply(playerId) : ItemStack.EMPTY;
            task.executeBatch(world, container, tool, budget);

            if (task.isComplete()) {
                it.remove();
            }
        }
    }

    /**
     * Ticks active tasks on the live MinecraftServer during END_SERVER_TICK.
     *
     * @param server live Minecraft server instance
     */
    public void tick(MinecraftServer server) {
        serverTickCounter++;
        if (server == null) {
            return;
        }
        if ((serverTickCounter % ServerCoopBroadcastHelper.COOP_HEARTBEAT_INTERVAL_TICKS) == 0L) {
            ServerCoopBroadcastHelper.broadcastHeartbeat(server);
        }
        if (activeTasks.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, PathBuildTask>> it = activeTasks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PathBuildTask> entry = it.next();
            UUID playerId = entry.getKey();
            PathBuildTask task = entry.getValue();

            if (task.isComplete()) {
                ServerPlayer donePlayer = server.getPlayerList().getPlayer(playerId);
                if (donePlayer != null && !donePlayer.hasDisconnected()) {
                    ServerInteractionHandler.clearActiveBuildVisual(donePlayer);
                    if (ServerPlayNetworking.canSend(donePlayer, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(donePlayer, new BuildProgressPayload(
                                task.getCurrentProgressIndex(), task.getEffectiveTotalBlocks(), true, task.isCancelled()));
                    }
                } else {
                    ServerCoopBroadcastHelper.removeActiveBuild(playerId);
                }
                it.remove();
                lastSentProgress.remove(playerId);
                lastPauseNotifyTick.remove(playerId);
                continue;
            }

            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player == null || player.hasDisconnected()) {
                task.cancel();
                it.remove();
                lastSentProgress.remove(playerId);
                lastPauseNotifyTick.remove(playerId);
                ServerCoopBroadcastHelper.removeActiveBuild(playerId);
                continue;
            }

            // Pause execution while player is dead on death screen (AFTER_RESPAWN will cancel & refund safely to live player)
            if (!player.isAlive()) {
                continue;
            }

            if (player.level() instanceof ServerLevel serverLevel) {
                // Cancel & refund if player switched to Spectator/Adventure, or if a Creative task lost Creative mode mid-build
                boolean lostCreativePrivileges = task.isCreative()
                        && !(player.isCreative() || player.getAbilities().instabuild);
                if (!ServerInteractionHandler.canPlayerModifyWorld(player) || lostCreativePrivileges) {
                    boolean hadUpfrontDeductions = task.hasUpfrontDeductions();
                    task.cancel(player, resolveOriginWorld(task, serverLevel));
                    it.remove();
                    lastSentProgress.remove(playerId);
                    lastPauseNotifyTick.remove(playerId);
                    String cancelMsg = lostCreativePrivileges
                            ? "§7[§6Pavelet§7] §eCreative path construction cancelled after leaving Creative mode."
                            : (hadUpfrontDeductions
                                    ? "§7[§6Pavelet§7] §ePath construction cancelled due to gamemode change. Remaining materials refunded."
                                    : "§7[§6Pavelet§7] §ePath construction cancelled due to gamemode change.");
                    player.sendSystemMessage(Component.literal(cancelMsg), true);
                    ServerInteractionHandler.clearActiveBuildVisual(player);
                    if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
                    }
                    continue;
                }

                if (!task.isCreative() && !com.pavelet.config.PaveletConfig.getInstance().allowSurvivalAutoBuild) {
                    boolean hadUpfrontDeductions = task.hasUpfrontDeductions();
                    task.cancel(player, resolveOriginWorld(task, serverLevel));
                    it.remove();
                    lastSentProgress.remove(playerId);
                    lastPauseNotifyTick.remove(playerId);
                    String cancelMsg = hadUpfrontDeductions
                            ? "§7[§6Pavelet§7] §eSurvival auto-build was disabled by the server. Remaining materials refunded."
                            : "§7[§6Pavelet§7] §eSurvival auto-build was disabled by the server.";
                    player.sendSystemMessage(Component.literal(cancelMsg), true);
                    ServerInteractionHandler.clearActiveBuildVisual(player);
                    if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
                    }
                    continue;
                }

                if (task.isPersonalPreset()
                        && !com.pavelet.server.session.ServerCustomPresetManager.isPlayerAllowedCustomPresets(player)) {
                    boolean hadUpfrontDeductions = task.hasUpfrontDeductions();
                    task.cancel(player, resolveOriginWorld(task, serverLevel));
                    it.remove();
                    lastSentProgress.remove(playerId);
                    lastPauseNotifyTick.remove(playerId);
                    String cancelMsg = hadUpfrontDeductions
                            ? "§7[§6Pavelet§7] §eCustom personal presets were disabled by the server. Remaining materials refunded."
                            : "§7[§6Pavelet§7] §eCustom personal presets were disabled by the server.";
                    player.sendSystemMessage(Component.literal(cancelMsg), true);
                    ServerInteractionHandler.clearActiveBuildVisual(player);
                    if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
                    }
                    continue;
                }

                if (task.getDimension() != null && !task.getDimension().equals(serverLevel.dimension())) {
                    boolean hadUpfrontDeductions = task.hasUpfrontDeductions();
                    LevelAccessor originWorld = resolveOriginWorld(task, serverLevel);
                    task.cancel(player, originWorld);
                    it.remove();
                    lastSentProgress.remove(playerId);
                    lastPauseNotifyTick.remove(playerId);
                    String cancelMsg = hadUpfrontDeductions
                            ? "§7[§6Pavelet§7] §ePath construction cancelled due to dimension change. Remaining materials refunded."
                            : "§7[§6Pavelet§7] §ePath construction cancelled due to dimension change.";
                    player.sendSystemMessage(Component.literal(cancelMsg), true);
                    ServerInteractionHandler.clearActiveBuildVisual(player,
                            originWorld instanceof ServerLevel originSl ? originSl : null);
                    if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
                    }
                    continue;
                }

                task.executeBatch(serverLevel, player, batchBudget);
                int currentProgress = task.getCurrentProgressIndex();
                int total = task.getEffectiveTotalBlocks();
                boolean complete = task.isComplete();
                boolean cancelled = task.isCancelled();
                Item pausedMissing = (!complete && !cancelled) ? task.getPausedMissingItem() : null;

                if (complete || cancelled) {
                    ServerInteractionHandler.clearActiveBuildVisual(player);
                    lastPauseNotifyTick.remove(playerId);
                    if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player,
                                new BuildProgressPayload(currentProgress, total, complete, cancelled));
                    }
                } else if (pausedMissing != null) {
                    long lastPauseTick = lastPauseNotifyTick.getOrDefault(playerId, Long.MIN_VALUE);
                    if (lastPauseTick == Long.MIN_VALUE
                            || (serverTickCounter - lastPauseTick) >= PAUSE_NOTIFY_INTERVAL_TICKS) {
                        lastPauseNotifyTick.put(playerId, serverTickCounter);
                        String itemName = ServerFeedbackFormatter.formatItemName(pausedMissing);
                        player.sendSystemMessage(Component.literal(
                                "§6[Pavelet] §ePaused — Missing " + itemName + " §7(Restock or /pvl cancel)"), true);
                    }
                } else {
                    lastPauseNotifyTick.remove(playerId);
                    ProgressPacketState prevState = lastSentProgress.get(playerId);
                    boolean shouldSend = prevState == null
                            || prevState.placed() != currentProgress
                            || prevState.total() != total
                            || (serverTickCounter - prevState.sentTick()) >= PROGRESS_HEARTBEAT_TICKS;

                    if (shouldSend && ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                        ServerPlayNetworking.send(player,
                                new BuildProgressPayload(currentProgress, total, false, false));
                        lastSentProgress.put(playerId, new ProgressPacketState(currentProgress, total, serverTickCounter));
                    }
                }
            }

            if (task.isComplete()) {
                it.remove();
                lastSentProgress.remove(playerId);
                lastPauseNotifyTick.remove(playerId);
            }
        }
    }

    public int getBatchBudget() {
        return batchBudget;
    }

    public void setBatchBudget(int batchBudget) {
        this.batchBudget = Math.clamp(batchBudget, 5, 500);
    }
}
