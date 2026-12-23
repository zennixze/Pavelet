package com.pavelet.server.session;

import com.pavelet.config.PaveletConfig;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative waypoint session tracking active path control nodes per player.
 */
public class ServerWaypointSession {

    public enum AddWaypointStatus {
        ADDED,
        INVALID_POSITION,
        MAX_WAYPOINTS_REACHED,
        TOO_CLOSE,
        SEGMENT_TOO_LONG,
        TOTAL_LENGTH_EXCEEDED
    }

    public static final double MIN_DISTANCE_BETWEEN_WAYPOINTS = 1.5;
    public static final double MIN_DISTANCE_SQUARED = MIN_DISTANCE_BETWEEN_WAYPOINTS * MIN_DISTANCE_BETWEEN_WAYPOINTS;
    public static final int MAX_WAYPOINTS = 100;

    private static final Map<UUID, ServerWaypointSession> SESSIONS = new ConcurrentHashMap<>();

    private final List<BlockPos> waypoints = new ArrayList<>();
    private final List<BlockPos> redoStack = new ArrayList<>();

    /**
     * Retrieves or initializes the waypoint session associated with a player UUID.
     *
     * @param playerId player UUID
     * @return active ServerWaypointSession
     */
    public static ServerWaypointSession getSession(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId must not be null");
        return SESSIONS.computeIfAbsent(playerId, id -> new ServerWaypointSession());
    }

    /**
     * Removes and resets the session for a player upon completion or disconnect.
     *
     * @param playerId player UUID
     */
    public static void removeSession(UUID playerId) {
        if (playerId != null) {
            SESSIONS.remove(playerId);
        }
    }

    /**
     * Clears all active player sessions (e.g. on server reload or testing).
     */
    public static void clearAll() {
        SESSIONS.clear();
    }

    /**
     * Computes cumulative Euclidean length across consecutive waypoint nodes.
     */
    public static double computeTotalPathLength(List<BlockPos> points) {
        if (points == null || points.size() < 2) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 1; i < points.size(); i++) {
            total += Math.sqrt(points.get(i).distSqr(points.get(i - 1)));
        }
        return total;
    }

    /**
     * Validates whether a candidate next waypoint can be appended under current session & config constraints.
     */
    public static AddWaypointStatus validateNextWaypoint(List<BlockPos> currentWaypoints, BlockPos candidatePos) {
        if (candidatePos == null) {
            return AddWaypointStatus.INVALID_POSITION;
        }
        int currentSize = currentWaypoints != null ? currentWaypoints.size() : 0;
        if (currentSize >= MAX_WAYPOINTS) {
            return AddWaypointStatus.MAX_WAYPOINTS_REACHED;
        }
        if (currentSize > 0) {
            BlockPos last = currentWaypoints.get(currentSize - 1);
            double distSq = candidatePos.distSqr(last);
            if (distSq < MIN_DISTANCE_SQUARED) {
                return AddWaypointStatus.TOO_CLOSE;
            }
            PaveletConfig config = PaveletConfig.getInstance();
            double segDist = Math.sqrt(distSq);
            if (segDist > config.maxSegmentLength) {
                return AddWaypointStatus.SEGMENT_TOO_LONG;
            }
            double totalAfter = computeTotalPathLength(currentWaypoints) + segDist;
            if (totalAfter > config.maxTotalPathLength) {
                return AddWaypointStatus.TOTAL_LENGTH_EXCEEDED;
            }
        }
        return AddWaypointStatus.ADDED;
    }

    /**
     * Attempts to append a waypoint node to this session and returns the detailed validation status.
     */
    public synchronized AddWaypointStatus addWaypointWithStatus(BlockPos pos) {
        AddWaypointStatus status = validateNextWaypoint(waypoints, pos);
        if (status != AddWaypointStatus.ADDED) {
            return status;
        }
        waypoints.add(pos.immutable());
        redoStack.clear();
        return AddWaypointStatus.ADDED;
    }

    /**
     * Attempts to append a waypoint node to this session.
     * Enforces minimum distance (1.5 blocks), maxSegmentLength, maxTotalPathLength,
     * and maximum session capacity of MAX_WAYPOINTS.
     *
     * @param pos the target block position
     * @return true if accepted and added; false if rejected
     */
    public synchronized boolean addWaypoint(BlockPos pos) {
        return addWaypointWithStatus(pos) == AddWaypointStatus.ADDED;
    }

    /**
     * Removes and returns the most recently placed waypoint node.
     *
     * @return Optional containing the removed BlockPos, or empty if session has no nodes
     */
    public synchronized Optional<BlockPos> undoWaypoint() {
        if (waypoints.isEmpty()) {
            return Optional.empty();
        }
        BlockPos removed = waypoints.remove(waypoints.size() - 1);
        redoStack.add(removed);
        return Optional.of(removed);
    }

    /**
     * Re-applies and returns the most recently undone waypoint node if still within configured path limits.
     *
     * @return Optional containing the re-added BlockPos, or empty if redo stack is empty or limits are exceeded
     */
    public synchronized Optional<BlockPos> redoWaypoint() {
        if (redoStack.isEmpty()) {
            return Optional.empty();
        }
        BlockPos candidate = redoStack.get(redoStack.size() - 1);
        if (validateNextWaypoint(waypoints, candidate) != AddWaypointStatus.ADDED) {
            return Optional.empty();
        }
        redoStack.remove(redoStack.size() - 1);
        waypoints.add(candidate);
        return Optional.of(candidate);
    }

    public synchronized double getTotalPathLength() {
        return computeTotalPathLength(waypoints);
    }

    public synchronized boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public synchronized int getRedoCount() {
        return redoStack.size();
    }

    /**
     * Clears all recorded waypoint nodes and redo history.
     */
    public synchronized void clearWaypoints() {
        waypoints.clear();
        redoStack.clear();
    }

    /**
     * Returns an unmodifiable snapshot of the current waypoint nodes.
     *
     * @return List of BlockPos waypoints
     */
    public synchronized List<BlockPos> getWaypoints() {
        return Collections.unmodifiableList(new ArrayList<>(waypoints));
    }

    /**
     * Returns the total count of waypoint nodes in this session.
     */
    public synchronized int size() {
        return waypoints.size();
    }

    /**
     * Checks if this session contains zero waypoint nodes.
     */
    public synchronized boolean isEmpty() {
        return waypoints.isEmpty();
    }
}
