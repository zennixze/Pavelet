package com.pavelet.server.interaction;

import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import com.pavelet.server.session.ServerWaypointSession;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles proximity broadcasting, active build-route persistence, and periodic heartbeats
 * of co-op waypoint sessions to nearby teammates.
 */
public final class ServerCoopBroadcastHelper {

    public static final double PROXIMITY_RADIUS = 48.0;
    public static final double PROXIMITY_RADIUS_SQ = PROXIMITY_RADIUS * PROXIMITY_RADIUS;
    public static final int COOP_HEARTBEAT_INTERVAL_TICKS = 300; // 15 seconds

    public record ActiveBuildRoute(List<BlockPos> waypoints, int radius, Identifier presetId, ResourceKey<Level> dimension) {
        public ActiveBuildRoute {
            waypoints = waypoints != null ? List.copyOf(waypoints) : List.of();
        }

        public ActiveBuildRoute(List<BlockPos> waypoints, int radius, Identifier presetId) {
            this(waypoints, radius, presetId, null);
        }
    }

    private static final Map<UUID, ActiveBuildRoute> activeCoopBuilds = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<UUID>> activeViewersByBuilder = new ConcurrentHashMap<>();

    private ServerCoopBroadcastHelper() {}

    /**
     * Pure recipient eligibility check for co-op proximity broadcasting.
     * Uses adaptive scoreboard team filtering: when the builder belongs to a team,
     * active updates go only to allied teammates; when teamless, all nearby players
     * within range receive updates. Clear packets broadcast to all nearby players
     * (and across the level in {@link #broadcastCoopClear}) so stale previews are
     * cleaned up even after team changes or walking out of range.
     */
    public static boolean isEligibleCoopRecipient(
            boolean samePlayer,
            double distanceSq,
            boolean builderHasTeam,
            boolean isAllied,
            boolean clear
    ) {
        if (samePlayer || distanceSq > PROXIMITY_RADIUS_SQ) {
            return false;
        }
        if (clear || !builderHasTeam) {
            return true;
        }
        return isAllied;
    }

    /**
     * Registers an actively constructing Survival path route so nearby teammates continue
     * seeing the builder's corridor in Amber ("Building") until completion or cancellation.
     */
    public static void registerActiveBuild(
            ServerPlayer builder,
            List<BlockPos> waypoints,
            int radius,
            Identifier presetId
    ) {
        if (builder == null || waypoints == null || waypoints.size() < 2) {
            return;
        }
        ResourceKey<Level> dim = builder.level() instanceof ServerLevel sl ? sl.dimension() : null;
        ActiveBuildRoute route = new ActiveBuildRoute(waypoints, radius > 0 ? radius : 3, presetId, dim);
        activeCoopBuilds.put(builder.getUUID(), route);
        broadcastActiveBuild(builder, route);
    }

    /**
     * Clears any tracked active build route for a player. If the player currently has a new
     * plotting waypoint session open, re-broadcasts that plotting session; otherwise clears co-op visuals.
     */
    public static void clearActiveBuild(ServerPlayer builder) {
        clearActiveBuild(builder, null);
    }

    /**
     * Clears any tracked active build route for a player, optionally targeting an explicit origin level
     * (for dimension-mismatch fallbacks where {@code builder.level()} is already the destination dimension).
     */
    public static void clearActiveBuild(ServerPlayer builder, ServerLevel explicitOriginLevel) {
        if (builder == null) {
            return;
        }
        ActiveBuildRoute removed = activeCoopBuilds.remove(builder.getUUID());
        if (removed == null) {
            return;
        }
        if (explicitOriginLevel != null) {
            broadcastCoopClear(builder, explicitOriginLevel);
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(builder.getUUID());
        if (!session.isEmpty()) {
            broadcastCoopWaypoints(builder, session, false);
        } else if (builder.level() instanceof ServerLevel level && level != explicitOriginLevel) {
            broadcastCoopClear(builder, level);
        }
    }

    public static void removeActiveBuild(UUID builderId) {
        if (builderId != null) {
            activeCoopBuilds.remove(builderId);
            activeViewersByBuilder.remove(builderId);
        }
    }

    public static boolean hasActiveBuild(UUID builderId) {
        return builderId != null && activeCoopBuilds.containsKey(builderId);
    }

    public static void clearAllActiveBuilds() {
        activeCoopBuilds.clear();
        activeViewersByBuilder.clear();
    }

    public static void broadcastCoopWaypoints(ServerPlayer builder, ServerWaypointSession session, boolean clear) {
        if (builder == null || !(builder.level() instanceof ServerLevel level)) {
            return;
        }
        List<BlockPos> waypoints = session != null ? session.getWaypoints() : List.of();
        boolean effectiveClear = clear || waypoints.isEmpty();
        if (effectiveClear) {
            ActiveBuildRoute activeBuild = activeCoopBuilds.get(builder.getUUID());
            if (activeBuild != null && !activeBuild.waypoints().isEmpty()) {
                broadcastActiveBuild(builder, activeBuild);
            } else {
                broadcastCoopClear(builder, level);
            }
            return;
        }

        PlayerPaveletData data = ServerInteractionHandler.getPlayerData(builder);
        int radius = data.radiusOverride() > 0 ? data.radiusOverride() : 3;
        Identifier preset = data.activePreset();
        broadcastPayload(builder, level, waypoints, radius, preset, false);
    }

    private static void broadcastActiveBuild(ServerPlayer builder, ActiveBuildRoute route) {
        if (builder == null || route == null || route.waypoints().isEmpty()
                || !(builder.level() instanceof ServerLevel level)) {
            return;
        }
        if (route.dimension() != null && !route.dimension().equals(level.dimension())) {
            return;
        }
        broadcastPayload(builder, level, route.waypoints(), route.radius(), route.presetId(), true);
    }

    /**
     * Pure helper returning viewer UUIDs that previously held an active preview for a builder
     * but are no longer eligible (e.g. after a scoreboard team change or walking out of range).
     */
    public static Set<UUID> computeRevokedViewers(Set<UUID> previousViewers, Set<UUID> currentEligibleViewers) {
        if (previousViewers == null || previousViewers.isEmpty()) {
            return Set.of();
        }
        Set<UUID> revoked = new HashSet<>();
        for (UUID viewerId : previousViewers) {
            if (currentEligibleViewers == null || !currentEligibleViewers.contains(viewerId)) {
                revoked.add(viewerId);
            }
        }
        return revoked;
    }

    private static void broadcastPayload(
            ServerPlayer builder,
            ServerLevel level,
            List<BlockPos> waypoints,
            int radius,
            Identifier preset,
            boolean building
    ) {
        UUID builderId = builder.getUUID();
        String builderName = builder.getName().getString();
        SyncCoopWaypointsPayload payload = new SyncCoopWaypointsPayload(
                builderId, builderName, waypoints, radius, preset, false, building
        );

        Set<UUID> currentEligible = new HashSet<>();
        boolean builderHasTeam = builder.getTeam() != null;
        for (ServerPlayer other : level.players()) {
            boolean samePlayer = other.getUUID().equals(builderId);
            double distSq = other.distanceToSqr(builder);
            boolean allied = !samePlayer && builderHasTeam && builder.isAlliedTo(other);
            if (isEligibleCoopRecipient(samePlayer, distSq, builderHasTeam, allied, false)) {
                if (ServerPlayNetworking.canSend(other, SyncCoopWaypointsPayload.TYPE)) {
                    ServerPlayNetworking.send(other, payload);
                    currentEligible.add(other.getUUID());
                }
            }
        }

        // Immediately clear stale routes from viewers who became ineligible (e.g. scoreboard team change)
        Set<UUID> prevViewers = activeViewersByBuilder.put(builderId, ConcurrentHashMap.newKeySet());
        Set<UUID> trackedSet = activeViewersByBuilder.get(builderId);
        if (trackedSet != null) {
            trackedSet.addAll(currentEligible);
        }
        Set<UUID> revoked = computeRevokedViewers(prevViewers, currentEligible);
        if (!revoked.isEmpty()) {
            SyncCoopWaypointsPayload clearPayload = new SyncCoopWaypointsPayload(
                    builderId, builderName, List.of(), 3, null, true, false
            );
            for (ServerPlayer other : level.players()) {
                if (revoked.contains(other.getUUID())
                        && ServerPlayNetworking.canSend(other, SyncCoopWaypointsPayload.TYPE)) {
                    ServerPlayNetworking.send(other, clearPayload);
                }
            }
        }
    }

    /**
     * Periodic server heartbeat re-broadcasting active plotting and building routes so viewers never
     * lose live previews to client TTL expiry (e.g., after toggling Co-Op Previews OFF -> ON or walking into range).
     */
    public static void broadcastHeartbeat(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer builder : server.getPlayerList().getPlayers()) {
            if (builder == null || builder.hasDisconnected()) {
                continue;
            }
            ServerWaypointSession session = ServerWaypointSession.getSession(builder.getUUID());
            if (!session.isEmpty()) {
                broadcastCoopWaypoints(builder, session, false);
            } else {
                ActiveBuildRoute activeBuild = activeCoopBuilds.get(builder.getUUID());
                if (activeBuild != null && !activeBuild.waypoints().isEmpty()) {
                    broadcastActiveBuild(builder, activeBuild);
                }
            }
        }
    }

    /**
     * Immediately sends any nearby active plotting/building routes to a newly joined Pavelet viewer.
     */
    public static void syncActiveRoutesToViewer(ServerPlayer viewer) {
        if (viewer == null || !(viewer.level() instanceof ServerLevel level)
                || !ServerPlayNetworking.canSend(viewer, SyncCoopWaypointsPayload.TYPE)) {
            return;
        }
        for (ServerPlayer builder : level.players()) {
            if (builder == null || builder.getUUID().equals(viewer.getUUID())) {
                continue;
            }
            ServerWaypointSession session = ServerWaypointSession.getSession(builder.getUUID());
            ActiveBuildRoute activeBuild = activeCoopBuilds.get(builder.getUUID());
            List<BlockPos> waypoints;
            int radius;
            Identifier preset;
            boolean building;

            if (!session.isEmpty()) {
                PlayerPaveletData data = ServerInteractionHandler.getPlayerData(builder);
                waypoints = session.getWaypoints();
                radius = data.radiusOverride() > 0 ? data.radiusOverride() : 3;
                preset = data.activePreset();
                building = false;
            } else if (activeBuild != null && !activeBuild.waypoints().isEmpty()
                    && (activeBuild.dimension() == null || activeBuild.dimension().equals(level.dimension()))) {
                waypoints = activeBuild.waypoints();
                radius = activeBuild.radius();
                preset = activeBuild.presetId();
                building = true;
            } else {
                continue;
            }

            boolean builderHasTeam = builder.getTeam() != null;
            double distSq = viewer.distanceToSqr(builder);
            boolean allied = builderHasTeam && builder.isAlliedTo(viewer);
            if (isEligibleCoopRecipient(false, distSq, builderHasTeam, allied, false)) {
                ServerPlayNetworking.send(viewer, new SyncCoopWaypointsPayload(
                        builder.getUUID(), builder.getName().getString(), waypoints, radius, preset, false, building
                ));
                activeViewersByBuilder
                        .computeIfAbsent(builder.getUUID(), id -> ConcurrentHashMap.newKeySet())
                        .add(viewer.getUUID());
            }
        }
    }

    /**
     * Broadcasts a co-op clear packet to all Pavelet clients in the target level regardless of distance,
     * ensuring viewers who moved or were left >48 blocks behind never keep stale ghost routes.
     */
    public static void broadcastCoopClear(ServerPlayer builder, ServerLevel targetLevel) {
        if (builder == null || targetLevel == null) {
            return;
        }
        UUID builderId = builder.getUUID();
        activeViewersByBuilder.remove(builderId);
        String builderName = builder.getName().getString();
        SyncCoopWaypointsPayload clearPayload = new SyncCoopWaypointsPayload(
                builderId, builderName, List.of(), 3, null, true, false
        );
        for (ServerPlayer other : targetLevel.players()) {
            if (!other.getUUID().equals(builderId)
                    && ServerPlayNetworking.canSend(other, SyncCoopWaypointsPayload.TYPE)) {
                ServerPlayNetworking.send(other, clearPayload);
            }
        }
    }
}
