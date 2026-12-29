package com.pavelet.client.session;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.core.generator.PathGenerator;
import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.Point3d;
import com.pavelet.core.math.SplineSampler;
import com.pavelet.data.preset.PathPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Client-side waypoint session storing active path control nodes, cached Catmull-Rom spline,
 * equidistant render samples, and planned ground block states.
 */
public class ClientWaypointSession {

    private static final ClientWaypointSession INSTANCE = new ClientWaypointSession();

    private final List<BlockPos> waypoints = new ArrayList<>();
    private final List<BlockPos> redoStack = new ArrayList<>();
    private CatmullRomSpline cachedSpline = null;
    private List<Point3d> cachedRenderSamples = null;
    private double cachedRenderStep = -1.0;

    private Map<BlockPos, BlockState> cachedPlannedStates = null;
    private int cachedRadius = -1;
    private PathPreset cachedPreset = null;
    private boolean cachedProtectCoreZone = true;
    private boolean cachedAllowPaletteBlockMatch = true;

    private ClientWaypointSession() {
        // Singleton constructor
    }

    public static ClientWaypointSession getInstance() {
        return INSTANCE;
    }

    public synchronized void addWaypoint(BlockPos pos) {
        if (pos == null) {
            return;
        }
        waypoints.add(pos.immutable());
        redoStack.clear();
        recomputeSpline();
    }

    public synchronized Optional<BlockPos> undoWaypoint() {
        if (waypoints.isEmpty()) {
            return Optional.empty();
        }
        BlockPos removed = waypoints.remove(waypoints.size() - 1);
        redoStack.add(removed);
        recomputeSpline();
        return Optional.of(removed);
    }

    public synchronized Optional<BlockPos> redoWaypoint() {
        if (redoStack.isEmpty()) {
            return Optional.empty();
        }
        BlockPos restored = redoStack.remove(redoStack.size() - 1);
        waypoints.add(restored);
        recomputeSpline();
        return Optional.of(restored);
    }

    public synchronized boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public synchronized int getRedoCount() {
        return redoStack.size();
    }

    public synchronized void clear() {
        waypoints.clear();
        redoStack.clear();
        recomputeSpline();
        PaveletServerState.setStencilLocked(false);
        BlueprintProgressTracker.reset();
    }

    public synchronized void setWaypoints(List<BlockPos> points) {
        waypoints.clear();
        redoStack.clear();
        if (points != null) {
            for (BlockPos p : points) {
                if (p != null) {
                    waypoints.add(p.immutable());
                }
            }
        }
        if (waypoints.size() < 2) {
            PaveletServerState.setStencilLocked(false);
        }
        recomputeSpline();
        BlueprintProgressTracker.reset();
    }

    public synchronized List<BlockPos> getWaypoints() {
        return Collections.unmodifiableList(new ArrayList<>(waypoints));
    }

    public synchronized boolean hasSpline() {
        return waypoints.size() >= 2;
    }

    public synchronized CatmullRomSpline getActiveSpline() {
        return cachedSpline;
    }

    /**
     * Returns cached equidistant 3D spline samples for rendering, avoiding per-frame allocations.
     */
    public synchronized List<Point3d> getOrComputeRenderSamples(double step) {
        if (waypoints.size() < 2) {
            return List.of();
        }
        if (cachedRenderSamples != null && Math.abs(cachedRenderStep - step) < 1e-6) {
            return cachedRenderSamples;
        }
        List<Point3d> renderPoints = waypoints.stream()
                .map(p -> new Point3d(p.getX() + 0.5, p.getY() + 0.05, p.getZ() + 0.5))
                .toList();
        CatmullRomSpline renderSpline = new CatmullRomSpline(renderPoints);
        SplineSampler sampler = new SplineSampler(renderSpline);
        cachedRenderSamples = sampler.sampleEquidistant(step);
        cachedRenderStep = step;
        return cachedRenderSamples;
    }

    public synchronized int size() {
        return waypoints.size();
    }

    public synchronized boolean isEmpty() {
        return waypoints.isEmpty();
    }

    /**
     * Retrieves or calculates the deterministic target BlockStates for planned ground positions.
     * Caches the result until waypoints, radius, preset content, or protectCoreZone change.
     */
    public synchronized Map<BlockPos, BlockState> getOrComputePlannedStates(
            LevelAccessor level,
            PathPreset preset,
            int radius
    ) {
        if (waypoints.size() < 2 || preset == null || radius < 1) {
            return Collections.emptyMap();
        }
        boolean protectCoreZone = PaveletServerState.getEffectiveConfig().protectCoreZone;
        boolean allowPaletteBlockMatch = PaveletServerState.shouldAllowPaletteBlockMatch(preset);
        if (cachedPlannedStates != null
                && radius == cachedRadius
                && protectCoreZone == cachedProtectCoreZone
                && allowPaletteBlockMatch == cachedAllowPaletteBlockMatch
                && Objects.equals(preset, cachedPreset)) {
            return cachedPlannedStates;
        }
        cachedRadius = radius;
        cachedPreset = preset;
        cachedProtectCoreZone = protectCoreZone;
        cachedAllowPaletteBlockMatch = allowPaletteBlockMatch;
        cachedPlannedStates = PathGenerator.computePlannedBlockStates(
                level, waypoints, preset, radius, protectCoreZone, allowPaletteBlockMatch);
        return cachedPlannedStates;
    }

    /**
     * Returns the cached planned states only if they already match the requested preset, radius,
     * and protectCoreZone without mutating or clobbering the session cache (safe for GUI draft previews).
     */
    public synchronized Map<BlockPos, BlockState> getCachedPlannedStatesIfMatching(
            PathPreset preset,
            int radius,
            boolean protectCoreZone
    ) {
        return getCachedPlannedStatesIfMatching(
                preset, radius, protectCoreZone, PaveletServerState.shouldAllowPaletteBlockMatch(preset));
    }

    public synchronized Map<BlockPos, BlockState> getCachedPlannedStatesIfMatching(
            PathPreset preset,
            int radius,
            boolean protectCoreZone,
            boolean allowPaletteBlockMatch
    ) {
        if (cachedPlannedStates != null
                && radius == cachedRadius
                && protectCoreZone == cachedProtectCoreZone
                && allowPaletteBlockMatch == cachedAllowPaletteBlockMatch
                && Objects.equals(preset, cachedPreset)) {
            return cachedPlannedStates;
        }
        return null;
    }

    public synchronized void invalidateCache() {
        this.cachedRenderSamples = null;
        // Preserve frozen planned block positions while a Visual Blueprint stencil is locked
        // so dug-out AIR holes never re-scan down to y - 1 when saving settings or reloading config.
        if (!PaveletServerState.isStencilLocked() || this.cachedPlannedStates == null) {
            this.cachedPlannedStates = null;
        }
    }

    /**
     * Forces full cache invalidation including any frozen locked Blueprint snapshot.
     */
    public synchronized void forceInvalidateCache() {
        this.cachedPlannedStates = null;
        this.cachedRenderSamples = null;
    }

    private void recomputeSpline() {
        this.cachedPlannedStates = null;
        this.cachedRenderSamples = null;
        if (waypoints.size() >= 2) {
            List<Point3d> points = waypoints.stream()
                    .map(p -> new Point3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5))
                    .toList();
            this.cachedSpline = new CatmullRomSpline(points);
        } else {
            this.cachedSpline = null;
        }
    }
}
