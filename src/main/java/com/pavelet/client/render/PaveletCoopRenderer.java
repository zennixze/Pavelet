package com.pavelet.client.render;

import com.pavelet.config.PaveletConfig;
import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.Point3d;
import com.pavelet.core.math.SplineSampler;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.AbstractLevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles in-world rendering and state management for multiplayer co-op waypoint sessions.
 * Renders nearby team members' active path splines with distinct lavender and violet tints,
 * caching equidistant spline samples per update and auto-expiring stale entries.
 */
public final class PaveletCoopRenderer {

    public static final long COOP_SESSION_TTL_MS = 120_000L;

    private record CachedCoopEntry(
            SyncCoopWaypointsPayload payload,
            List<Point3d> samples,
            long lastUpdatedMs
    ) {}

    private static final Map<UUID, CachedCoopEntry> activeCoopSessions = new ConcurrentHashMap<>();
    private static final double SPLINE_STEP = 0.5;
    private static final int LAVENDER_CENTERLINE = ARGB.color(240, 192, 132, 252);
    private static final int VIOLET_RAIL = ARGB.color(240, 168, 85, 247);
    private static final int LAVENDER_BEACON = ARGB.color(255, 192, 132, 252);
    private static final int AMBER_CENTERLINE = ARGB.color(245, 255, 179, 71);
    private static final int AMBER_RAIL = ARGB.color(240, 245, 158, 11);
    private static final int AMBER_BEACON = ARGB.color(255, 255, 191, 90);

    private PaveletCoopRenderer() {}

    public static void updateCoopSession(SyncCoopWaypointsPayload payload) {
        updateCoopSession(payload, System.currentTimeMillis());
    }

    public static void updateCoopSession(SyncCoopWaypointsPayload payload, long timestampMs) {
        if (payload == null || payload.builderId() == null) return;
        if (payload.clear() || payload.waypoints().isEmpty()) {
            activeCoopSessions.remove(payload.builderId());
        } else {
            List<Point3d> samples = computeRenderSamples(payload.waypoints());
            activeCoopSessions.put(payload.builderId(), new CachedCoopEntry(payload, samples, timestampMs));
        }
    }

    private static List<Point3d> computeRenderSamples(List<BlockPos> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            return List.of();
        }
        List<Point3d> points = waypoints.stream()
                .map(p -> new Point3d(p.getX() + 0.5, p.getY() + 0.05, p.getZ() + 0.5))
                .toList();
        CatmullRomSpline spline = new CatmullRomSpline(points);
        SplineSampler sampler = new SplineSampler(spline);
        return sampler.sampleEquidistant(SPLINE_STEP);
    }

    public static void removeCoopSession(UUID builderId) {
        if (builderId != null) {
            activeCoopSessions.remove(builderId);
        }
    }

    public static void clearCoopSessions() {
        activeCoopSessions.clear();
    }

    /**
     * Removes co-op sessions that have not received an update within {@link #COOP_SESSION_TTL_MS}.
     *
     * @return number of expired entries removed
     */
    public static int pruneExpiredSessions(long nowMs) {
        int removed = 0;
        var it = activeCoopSessions.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (nowMs - entry.getValue().lastUpdatedMs() > COOP_SESSION_TTL_MS) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public static Map<UUID, SyncCoopWaypointsPayload> getActiveCoopSessions() {
        Map<UUID, SyncCoopWaypointsPayload> snapshot = new LinkedHashMap<>();
        for (var entry : activeCoopSessions.entrySet()) {
            snapshot.put(entry.getKey(), entry.getValue().payload());
        }
        return Collections.unmodifiableMap(snapshot);
    }

    public static String formatRouteLabel(String builderName) {
        return formatRouteLabel(builderName, false);
    }

    public static String formatRouteLabel(String builderName, boolean building) {
        String name = (builderName != null && !builderName.isBlank()) ? builderName : "Builder";
        return building ? (name + "'s Route (Building)") : (name + "'s Route");
    }

    public static void render(AbstractLevelRenderContext context) {
        if (!PaveletConfig.getInstance().showCoopPreviews || activeCoopSessions.isEmpty()) {
            return;
        }

        pruneExpiredSessions(System.currentTimeMillis());
        if (activeCoopSessions.isEmpty()) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.gameRenderer == null || client.gameRenderer.mainCamera() == null) {
            return;
        }

        Vec3 cameraPos = client.gameRenderer.mainCamera().position();

        for (CachedCoopEntry cached : activeCoopSessions.values()) {
            SyncCoopWaypointsPayload session = cached.payload();
            List<BlockPos> waypoints = session.waypoints();
            if (waypoints == null || waypoints.isEmpty()) {
                continue;
            }

            int totalWp = waypoints.size();
            int radius = session.radius() > 0 ? session.radius() : 3;
            boolean building = session.building();
            int beaconPrimary = building ? AMBER_BEACON : LAVENDER_BEACON;
            int centerlineColor = building ? AMBER_CENTERLINE : LAVENDER_CENTERLINE;
            int railColor = building ? AMBER_RAIL : VIOLET_RAIL;

            // 1. Waypoint Beacon Pins & Cuboid Wireframes
            for (int i = 0; i < totalWp; i++) {
                BlockPos wp = waypoints.get(i);
                if (!PaveletWorldRenderer.isWithinDistance(cameraPos, wp, PaveletWorldRenderer.MAX_RENDER_DISTANCE)) {
                    continue;
                }
                int pinColor = (i == 0) ? beaconPrimary : railColor;
                Vec3 p1 = new Vec3(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5);
                Vec3 p2 = new Vec3(wp.getX() + 0.5, wp.getY() + 3.0, wp.getZ() + 0.5);
                Gizmos.line(p1, p2, pinColor, (i == 0) ? 4.0f : 2.5f);
                Gizmos.cuboid(wp, GizmoStyle.stroke(pinColor, (i == 0) ? 2.5f : 1.5f));
                if (i == 0) {
                    Vec3 labelPos = new Vec3(wp.getX() + 0.5, wp.getY() + 3.45, wp.getZ() + 0.5);
                    Gizmos.billboardText(
                            formatRouteLabel(session.builderName(), building),
                            labelPos,
                            TextGizmo.Style.forColorAndCentered(beaconPrimary)
                    );
                }
            }

            // 2. Multi-Waypoint Spline Path & Dual Boundary Rails (using cached samples)
            double maxDistSq = PaveletWorldRenderer.MAX_RENDER_DISTANCE * PaveletWorldRenderer.MAX_RENDER_DISTANCE;
            List<Point3d> samples = cached.samples();
            if (samples.size() >= 2) {
                for (int i = 0; i < samples.size() - 1; i++) {
                    Point3d pt1 = samples.get(i);
                    Point3d pt2 = samples.get(i + 1);
                    if (cameraPos.distanceToSqr(pt1.x(), pt1.y(), pt1.z()) > maxDistSq
                            && cameraPos.distanceToSqr(pt2.x(), pt2.y(), pt2.z()) > maxDistSq) {
                        continue;
                    }

                    double dx = pt2.x() - pt1.x();
                    double dz = pt2.z() - pt1.z();
                    double len = Math.sqrt(dx * dx + dz * dz);
                    double nx = (len > 1e-4) ? -dz / len : 0.0;
                    double nz = (len > 1e-4) ? dx / len : 1.0;

                    double surfY1 = PaveletWorldRenderer.findSurfaceY(client.level, pt1.x(), pt1.z(), pt1.y());
                    double surfY2 = PaveletWorldRenderer.findSurfaceY(client.level, pt2.x(), pt2.z(), pt2.y());

                    // Centerline
                    Gizmos.line(new Vec3(pt1.x(), surfY1, pt1.z()), new Vec3(pt2.x(), surfY2, pt2.z()), centerlineColor, 3.0f);

                    // Dual Boundary Rails
                    if (radius > 0 && PaveletConfig.getInstance().showWaypointWidthPreview) {
                        double lx1 = pt1.x() + nx * radius, lz1 = pt1.z() + nz * radius;
                        double lx2 = pt2.x() + nx * radius, lz2 = pt2.z() + nz * radius;
                        double ly1 = PaveletWorldRenderer.findSurfaceY(client.level, lx1, lz1, pt1.y());
                        double ly2 = PaveletWorldRenderer.findSurfaceY(client.level, lx2, lz2, pt2.y());
                        Gizmos.line(new Vec3(lx1, ly1, lz1), new Vec3(lx2, ly2, lz2), railColor, 2.0f);

                        double rx1 = pt1.x() - nx * radius, rz1 = pt1.z() - nz * radius;
                        double rx2 = pt2.x() - nx * radius, rz2 = pt2.z() - nz * radius;
                        double ry1 = PaveletWorldRenderer.findSurfaceY(client.level, rx1, rz1, pt1.y());
                        double ry2 = PaveletWorldRenderer.findSurfaceY(client.level, rx2, rz2, pt2.y());
                        Gizmos.line(new Vec3(rx1, ry1, rz1), new Vec3(rx2, ry2, rz2), railColor, 2.0f);
                    }
                }
            }
        }
    }
}
