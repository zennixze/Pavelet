package com.pavelet.server.history;

import com.pavelet.api.event.PaveletBlockEditCallback;
import com.pavelet.util.PaveletMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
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

    public record UndoRedoResult(Status status, int blocksRestored, Component message) {
        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }
    }

    public static final int MAX_HISTORY_PER_PLAYER = 10;
    private static final CreativePathHistoryManager INSTANCE = new CreativePathHistoryManager();

    private final Map<UUID, Deque<PathChangeSet>> undoStacks = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<PathChangeSet>> redoStacks = new ConcurrentHashMap<>();

    private CreativePathHistoryManager() {}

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
        return applyHistoryTransition(player, true);
    }

    /**
     * Reverts the most recent path construction for a creative player.
     *
     * @param player server player executing undo
     * @return number of blocks restored, 0 if nothing to undo or blocked, or -1 if unauthorized (survival)
     */
    public synchronized int undo(ServerPlayer player) {
        UndoRedoResult result = undoWithResult(player);
        notifyIfBlocked(player, result);
        return result.blocksRestored();
    }

    /**
     * Re-applies the most recently undone path construction for a creative player and returns a structured result.
     */
    public synchronized UndoRedoResult redoWithResult(ServerPlayer player) {
        return applyHistoryTransition(player, false);
    }

    /**
     * Re-applies the most recently undone path construction for a creative player.
     *
     * @param player server player executing redo
     * @return number of blocks restored, 0 if nothing to redo or blocked, or -1 if unauthorized (survival)
     */
    public synchronized int redo(ServerPlayer player) {
        UndoRedoResult result = redoWithResult(player);
        notifyIfBlocked(player, result);
        return result.blocksRestored();
    }

    private UndoRedoResult applyHistoryTransition(ServerPlayer player, boolean isUndo) {
        String emptyKey = isUndo ? "pavelet.cmd.undo_empty" : "pavelet.cmd.redo_empty";
        String emptyFallback = isUndo ? "Nothing left to undo!" : "Nothing left to redo!";
        String action = isUndo ? "undo" : "redo";

        if (player == null) {
            return new UndoRedoResult(Status.EMPTY, 0, PaveletMessages.error(emptyKey, emptyFallback));
        }
        if (!isCreativePlayer(player)) {
            return new UndoRedoResult(Status.NOT_CREATIVE, -1,
                    PaveletMessages.error(
                            isUndo ? "pavelet.cmd.undo_creative_only" : "pavelet.cmd.redo_creative_only",
                            isUndo ? "Path undo is only available in Creative mode!" : "Path redo is only available in Creative mode!"));
        }

        Map<UUID, Deque<PathChangeSet>> sourceStacks = isUndo ? undoStacks : redoStacks;
        Map<UUID, Deque<PathChangeSet>> destStacks = isUndo ? redoStacks : undoStacks;

        Deque<PathChangeSet> sourceStack = sourceStacks.get(player.getUUID());
        if (sourceStack == null || sourceStack.isEmpty()) {
            return new UndoRedoResult(Status.EMPTY, 0, PaveletMessages.error(emptyKey, emptyFallback));
        }

        PathChangeSet changeSet = sourceStack.peek();
        if (player.level() instanceof ServerLevel) {
            ServerLevel level = resolveTargetLevel(player, changeSet);
            if (level == null) {
                return new UndoRedoResult(Status.MISSING_DIMENSION, 0,
                        PaveletMessages.error(
                                isUndo ? "pavelet.cmd.undo_missing_dimension" : "pavelet.cmd.redo_missing_dimension",
                                "Cannot " + action + ": original dimension (%s) is no longer loaded!",
                                changeSet.dimension().identifier().toString()));
            }

            for (BlockChangeSnapshot snapshot : changeSet.changes()) {
                if (!level.hasChunkAt(snapshot.pos())) {
                    return new UndoRedoResult(Status.UNLOADED_CHUNK, 0,
                            PaveletMessages.error(
                                    isUndo ? "pavelet.cmd.undo_unloaded_chunk" : "pavelet.cmd.redo_unloaded_chunk",
                                    "Cannot " + action + ": part of the path is in an unloaded chunk!"));
                }
                if (level.getServer() != null && level.getServer().isUnderSpawnProtection(level, snapshot.pos(), player)) {
                    return new UndoRedoResult(Status.SPAWN_PROTECTED, 0,
                            PaveletMessages.error(
                                    isUndo ? "pavelet.cmd.undo_spawn_protected" : "pavelet.cmd.redo_spawn_protected",
                                    "Cannot " + action + ": part of the path is within spawn protection!"));
                }
                BlockState targetState = isUndo ? snapshot.beforeState() : snapshot.afterState();
                InteractionResult result = PaveletBlockEditCallback.EVENT.invoker()
                        .onBlockEdit(level, player, snapshot.pos(), targetState);
                if (result == InteractionResult.FAIL) {
                    return new UndoRedoResult(Status.CLAIM_PROTECTED, 0,
                            PaveletMessages.error(
                                    isUndo ? "pavelet.cmd.undo_claim_protected" : "pavelet.cmd.redo_claim_protected",
                                    "Cannot " + action + ": part of the path is protected by land claims!"));
                }
            }

            sourceStack.pop();
            List<BlockChangeSnapshot> ordered = isUndo
                    ? sortForUndo(changeSet.changes())
                    : sortForRedo(changeSet.changes());
            for (BlockChangeSnapshot snapshot : ordered) {
                if (level.hasChunkAt(snapshot.pos())) {
                    placeRestoredBlock(level, snapshot.pos(), isUndo ? snapshot.beforeState() : snapshot.afterState());
                }
            }
        } else {
            sourceStack.pop();
        }

        Deque<PathChangeSet> destStack = destStacks.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
        while (destStack.size() >= MAX_HISTORY_PER_PLAYER) {
            destStack.removeLast();
        }
        destStack.push(changeSet);

        return new UndoRedoResult(Status.SUCCESS, changeSet.size(), null);
    }

    private static void notifyIfBlocked(ServerPlayer player, UndoRedoResult result) {
        if (!result.isSuccess() && player != null && result.message() != null
                && result.status() != Status.EMPTY && result.status() != Status.NOT_CREATIVE) {
            player.sendSystemMessage(result.message(), true);
        }
    }

    /**
     * Places a restored block state safely. For DoublePlantBlock halves, uses UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE
     * so placing the lower half before the upper half does not trigger immediate self-breakage.
     */
    private static void placeRestoredBlock(ServerLevel level, BlockPos pos, BlockState state) {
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
