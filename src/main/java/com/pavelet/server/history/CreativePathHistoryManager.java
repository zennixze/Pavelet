package com.pavelet.server.history;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative history manager for creative mode path construction undo and redo operations.
 * Maintains up to 10 historical change sets per player with FIFO eviction.
 */
public final class CreativePathHistoryManager {

    public enum Status {
        SUCCESS,
        EMPTY,
        NOT_CREATIVE,
        MISSING_DIMENSION,
        UNLOADED_CHUNK,
        SPAWN_PROTECTED,
        CLAIM_PROTECTED
    }

    public record UndoRedoResult(Status status, int blocksRestored, String message) {
        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }
    }

    public static final int MAX_HISTORY_PER_PLAYER = 10;
    private static final CreativePathHistoryManager INSTANCE = new CreativePathHistoryManager();

    private final Map<UUID, Deque<PathChangeSet>> undoStacks = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<PathChangeSet>> redoStacks = new ConcurrentHashMap<>();

    private CreativePathHistoryManager() {
        // Singleton
    }

    public static CreativePathHistoryManager getInstance() {
        return INSTANCE;
    }

    /**
     * Records a newly constructed path change set into the player's undo history.
     * Clears any existing redo history for this player.
     */
    public synchronized void recordChangeSet(UUID playerId, PathChangeSet changeSet) {
        if (playerId == null || changeSet == null || changeSet.isEmpty()) {
            return;
        }

        Deque<PathChangeSet> undoStack = undoStacks.computeIfAbsent(playerId, id -> new ArrayDeque<>());
        while (undoStack.size() >= MAX_HISTORY_PER_PLAYER) {
            undoStack.removeLast();
        }
        undoStack.push(changeSet);

        Deque<PathChangeSet> redoStack = redoStacks.get(playerId);
        if (redoStack != null) {
            redoStack.clear();
        }
    }

    /**
     * Resolves the exact target ServerLevel for a PathChangeSet without falling back to a mismatched dimension.
     */
    public static ServerLevel resolveTargetLevel(ServerPlayer player, PathChangeSet changeSet) {
        if (player == null || changeSet == null || !(player.level() instanceof ServerLevel playerLevel)) {
            return null;
        }
        if (playerLevel.getServer() != null) {
            return playerLevel.getServer().getLevel(changeSet.dimension());
        }
        return playerLevel.dimension().equals(changeSet.dimension()) ? playerLevel : null;
    }

    /**
     * Reverts the most recent path construction for a creative player and returns a structured result.
     */
    public synchronized UndoRedoResult undoWithResult(ServerPlayer player) {
        if (player == null) {
            return new UndoRedoResult(Status.EMPTY, 0, "§c[Pavelet] Nothing left to undo!");
        }
        if (!isCreativePlayer(player)) {
            return new UndoRedoResult(Status.NOT_CREATIVE, -1, "§c[Pavelet] Path undo is only available in Creative mode!");
        }

        Deque<PathChangeSet> undoStack = undoStacks.get(player.getUUID());
        if (undoStack == null || undoStack.isEmpty()) {
            return new UndoRedoResult(Status.EMPTY, 0, "§c[Pavelet] Nothing left to undo!");
        }

        PathChangeSet changeSet = undoStack.peek();
        if (player.level() instanceof ServerLevel) {
            ServerLevel level = resolveTargetLevel(player, changeSet);
            if (level == null) {
                return new UndoRedoResult(Status.MISSING_DIMENSION, 0,
                        "§c[Pavelet] Cannot undo: original dimension (" + changeSet.dimension().identifier() + ") is no longer loaded!");
            }

            for (BlockChangeSnapshot snapshot : changeSet.changes()) {
                if (!level.hasChunkAt(snapshot.pos())) {
                    return new UndoRedoResult(Status.UNLOADED_CHUNK, 0,
                            "§c[Pavelet] Cannot undo: part of the path is in an unloaded chunk!");
                }
                if (level.getServer() != null && level.getServer().isUnderSpawnProtection(level, snapshot.pos(), player)) {
                    return new UndoRedoResult(Status.SPAWN_PROTECTED, 0,
                            "§c[Pavelet] Cannot undo: part of the path is within spawn protection!");
                }
                net.minecraft.world.InteractionResult result = com.pavelet.api.event.PaveletBlockEditCallback.EVENT.invoker()
                        .onBlockEdit(level, player, snapshot.pos(), snapshot.beforeState());
                if (result == net.minecraft.world.InteractionResult.FAIL) {
                    return new UndoRedoResult(Status.CLAIM_PROTECTED, 0,
                            "§c[Pavelet] Cannot undo: part of the path is protected by land claims!");
                }
            }

            undoStack.pop();
            for (BlockChangeSnapshot snapshot : sortForUndo(changeSet.changes())) {
                if (level.hasChunkAt(snapshot.pos())) {
                    placeRestoredBlock(level, snapshot.pos(), snapshot.beforeState());
                }
            }
        } else {
            undoStack.pop();
        }

        Deque<PathChangeSet> redoStack = redoStacks.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        while (redoStack.size() >= MAX_HISTORY_PER_PLAYER) {
            redoStack.removeLast();
        }
        redoStack.push(changeSet);

        return new UndoRedoResult(Status.SUCCESS, changeSet.size(), null);
    }

    /**
     * Reverts the most recent path construction for a creative player.
     *
     * @param player server player executing undo
     * @return number of blocks restored, 0 if nothing to undo or blocked, or -1 if unauthorized (survival)
     */
    public synchronized int undo(ServerPlayer player) {
        UndoRedoResult result = undoWithResult(player);
        if (!result.isSuccess() && player != null && result.message() != null
                && result.status() != Status.EMPTY && result.status() != Status.NOT_CREATIVE) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(result.message()), true);
        }
        return result.blocksRestored();
    }

    /**
     * Re-applies the most recently undone path construction for a creative player and returns a structured result.
     */
    public synchronized UndoRedoResult redoWithResult(ServerPlayer player) {
        if (player == null) {
            return new UndoRedoResult(Status.EMPTY, 0, "§c[Pavelet] Nothing left to redo!");
        }
        if (!isCreativePlayer(player)) {
            return new UndoRedoResult(Status.NOT_CREATIVE, -1, "§c[Pavelet] Path redo is only available in Creative mode!");
        }

        Deque<PathChangeSet> redoStack = redoStacks.get(player.getUUID());
        if (redoStack == null || redoStack.isEmpty()) {
            return new UndoRedoResult(Status.EMPTY, 0, "§c[Pavelet] Nothing left to redo!");
        }

        PathChangeSet changeSet = redoStack.peek();
        if (player.level() instanceof ServerLevel) {
            ServerLevel level = resolveTargetLevel(player, changeSet);
            if (level == null) {
                return new UndoRedoResult(Status.MISSING_DIMENSION, 0,
                        "§c[Pavelet] Cannot redo: original dimension (" + changeSet.dimension().identifier() + ") is no longer loaded!");
            }

            for (BlockChangeSnapshot snapshot : changeSet.changes()) {
                if (!level.hasChunkAt(snapshot.pos())) {
                    return new UndoRedoResult(Status.UNLOADED_CHUNK, 0,
                            "§c[Pavelet] Cannot redo: part of the path is in an unloaded chunk!");
                }
                if (level.getServer() != null && level.getServer().isUnderSpawnProtection(level, snapshot.pos(), player)) {
                    return new UndoRedoResult(Status.SPAWN_PROTECTED, 0,
                            "§c[Pavelet] Cannot redo: part of the path is within spawn protection!");
                }
                net.minecraft.world.InteractionResult result = com.pavelet.api.event.PaveletBlockEditCallback.EVENT.invoker()
                        .onBlockEdit(level, player, snapshot.pos(), snapshot.afterState());
                if (result == net.minecraft.world.InteractionResult.FAIL) {
                    return new UndoRedoResult(Status.CLAIM_PROTECTED, 0,
                            "§c[Pavelet] Cannot redo: part of the path is protected by land claims!");
                }
            }

            redoStack.pop();
            for (BlockChangeSnapshot snapshot : sortForRedo(changeSet.changes())) {
                if (level.hasChunkAt(snapshot.pos())) {
                    placeRestoredBlock(level, snapshot.pos(), snapshot.afterState());
                }
            }
        } else {
            redoStack.pop();
        }

        Deque<PathChangeSet> undoStack = undoStacks.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        while (undoStack.size() >= MAX_HISTORY_PER_PLAYER) {
            undoStack.removeLast();
        }
        undoStack.push(changeSet);

        return new UndoRedoResult(Status.SUCCESS, changeSet.size(), null);
    }

    /**
     * Re-applies the most recently undone path construction for a creative player.
     *
     * @param player server player executing redo
     * @return number of blocks restored, 0 if nothing to redo or blocked, or -1 if unauthorized (survival)
     */
    public synchronized int redo(ServerPlayer player) {
        UndoRedoResult result = redoWithResult(player);
        if (!result.isSuccess() && player != null && result.message() != null
                && result.status() != Status.EMPTY && result.status() != Status.NOT_CREATIVE) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal(result.message()), true);
        }
        return result.blocksRestored();
    }

    /**
     * Places a restored block state safely. For DoublePlantBlock halves, uses UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE
     * so placing the lower half before the upper half does not trigger immediate self-breakage.
     */
    private static void placeRestoredBlock(ServerLevel level, net.minecraft.core.BlockPos pos, BlockState state) {
        int flags = (state.getBlock() instanceof DoublePlantBlock)
                ? (Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)
                : Block.UPDATE_ALL;
        level.setBlock(pos, state, flags);
    }

    public synchronized boolean canUndo(UUID playerId) {
        if (playerId == null) return false;
        Deque<PathChangeSet> stack = undoStacks.get(playerId);
        return stack != null && !stack.isEmpty();
    }

    public synchronized boolean canRedo(UUID playerId) {
        if (playerId == null) return false;
        Deque<PathChangeSet> stack = redoStacks.get(playerId);
        return stack != null && !stack.isEmpty();
    }

    public synchronized int getUndoCount(UUID playerId) {
        if (playerId == null) return 0;
        Deque<PathChangeSet> stack = undoStacks.get(playerId);
        return stack != null ? stack.size() : 0;
    }

    public synchronized int getRedoCount(UUID playerId) {
        if (playerId == null) return 0;
        Deque<PathChangeSet> stack = redoStacks.get(playerId);
        return stack != null ? stack.size() : 0;
    }

    public synchronized void clearHistory(UUID playerId) {
        if (playerId != null) {
            undoStacks.remove(playerId);
            redoStacks.remove(playerId);
        }
    }

    public synchronized void clearAll() {
        undoStacks.clear();
        redoStacks.clear();
    }

    /**
     * Sorts block change snapshots for undo restoration in ascending Y coordinate order.
     * Ensures supporting ground blocks at elevation Y are restored before foliage at elevation Y + 1.
     */
    public static List<BlockChangeSnapshot> sortForUndo(List<BlockChangeSnapshot> changes) {
        if (changes == null || changes.size() <= 1) {
            return changes != null ? changes : List.of();
        }
        return changes.stream()
                .sorted(Comparator.comparingInt(s -> s.pos().getY()))
                .toList();
    }

    /**
     * Sorts block change snapshots for redo application in descending Y coordinate order.
     * Ensures foliage at elevation Y + 1 is cleared before supporting ground at elevation Y is paved.
     */
    public static List<BlockChangeSnapshot> sortForRedo(List<BlockChangeSnapshot> changes) {
        if (changes == null || changes.size() <= 1) {
            return changes != null ? changes : List.of();
        }
        return changes.stream()
                .sorted(Comparator.comparingInt((BlockChangeSnapshot s) -> s.pos().getY()).reversed())
                .toList();
    }

    public static boolean isCreativePlayer(Player player) {
        if (player == null) {
            return false;
        }
        return !player.isSpectator() && (player.isCreative() || player.getAbilities().instabuild);
    }
}
