package com.pavelet.client.session;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.core.generator.PathGenerator;
import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.Point3d;
import com.pavelet.core.math.SplineSampler;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Client-side visual state for an actively executing Survival path build.
 * Kept separate from {@link ClientWaypointSession} so plotting a new path
 * never clobbers the 3D hologram guide of the currently building path.
 */
public final class ClientActiveBuildState {

    private static final ClientActiveBuildState INSTANCE = new ClientActiveBuildState();

    private List<BlockPos> waypoints = List.of();
    private int radius = 3;
    private Identifier presetId = null;
    private boolean active = false;

    private List<Point3d> cachedRenderSamples = null;
    private double cachedRenderStep = -1.0;
    private Map<BlockPos, BlockState> cachedPlannedStates = null;
    private PathPreset cachedPreset = null;
    private boolean cachedProtectCoreZone = true;
    private boolean cachedAllowPaletteBlockMatch = true;

    private ClientActiveBuildState() {
        // Singleton
    }

    public static ClientActiveBuildState getInstance() {
        return INSTANCE;
    }

    /**
     * Updates or clears active build state from a server sync payload.
     */
    public synchronized void update(SyncActiveBuildPayload payload) {
        if (payload == null || !payload.active() || payload.waypoints().size() < 2) {
            clear();
            return;
        }
        this.waypoints = List.copyOf(payload.waypoints());
        this.radius = Math.max(1, payload.radius());
        this.presetId = payload.presetId();
        this.active = true;
        invalidateCache();
    }

    /**
     * Clears the active build guide and all cached spline/block data.
     */
    public synchronized void clear() {
        this.waypoints = List.of();
        this.radius = 3;
        this.presetId = null;
        this.active = false;
        invalidateCache();
    }

    /**
     * Invalidates computed render samples and planned block states (e.g., on preset or config sync).
     */
    public synchronized void invalidateCache() {
        this.cachedRenderSamples = null;
        this.cachedRenderStep = -1.0;
        this.cachedPlannedStates = null;
        this.cachedPreset = null;
    }

    public synchronized boolean isActive() {
        return active && waypoints.size() >= 2;
    }

    public synchronized List<BlockPos> getWaypoints() {
        return waypoints;
    }

    public synchronized int getRadius() {
        return radius;
    }

    public synchronized Identifier getPresetId() {
        return presetId;
    }

    /**
     * Returns cached equidistant 3D centerline spline samples for active guide rendering.
     */
    public synchronized List<Point3d> getOrComputeRenderSamples(double step) {
        if (!isActive()) {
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

    /**
     * Returns cached deterministic target BlockStates for the active build route.
     */
    public synchronized Map<BlockPos, BlockState> getOrComputePlannedStates(LevelAccessor level, PathPreset preset) {
        if (!isActive() || level == null || preset == null || radius < 1) {
            return Collections.emptyMap();
        }
        boolean protectCoreZone = PaveletServerState.getEffectiveConfig().protectCoreZone;
        boolean allowPaletteBlockMatch = PaveletServerState.shouldAllowPaletteBlockMatch(preset);
        if (cachedPlannedStates != null
                && protectCoreZone == cachedProtectCoreZone
                && allowPaletteBlockMatch == cachedAllowPaletteBlockMatch
                && Objects.equals(preset, cachedPreset)) {
            return cachedPlannedStates;
        }
        cachedPreset = preset;
        cachedProtectCoreZone = protectCoreZone;
        cachedAllowPaletteBlockMatch = allowPaletteBlockMatch;
        cachedPlannedStates = PathGenerator.computePlannedBlockStates(
                level, waypoints, preset, radius, protectCoreZone, allowPaletteBlockMatch);
        return cachedPlannedStates;
    }
}
