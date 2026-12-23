package com.pavelet.client;

import com.pavelet.client.render.PaveletCoopRenderer;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

class CoopPreviewStateTest {

    record CoopSession(UUID id, String name, List<BlockPos> waypoints, int radius, Identifier presetId) {}

    @BeforeEach
    void setUp() {
        PaveletCoopRenderer.clearCoopSessions();
    }

    @Test
    @DisplayName("Co-op sessions map should add and clear sessions correctly")
    void testCoopSessionsMap() {
        Map<UUID, CoopSession> map = new ConcurrentHashMap<>();
        UUID builderId = UUID.randomUUID();

        map.put(builderId, new CoopSession(builderId, "Alex", List.of(new BlockPos(0, 64, 0)), 3, Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path")));
        assertEquals(1, map.size());

        map.remove(builderId);
        assertTrue(map.isEmpty());
    }

    @Test
    @DisplayName("PaveletCoopRenderer should store, update, and remove active co-op sessions")
    void testPaveletCoopRendererSessionManagement() {
        UUID builderId = UUID.randomUUID();
        SyncCoopWaypointsPayload payload = new SyncCoopWaypointsPayload(
                builderId,
                "Steve",
                List.of(new BlockPos(10, 64, 10), new BlockPos(20, 64, 20)),
                3,
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                false
        );

        PaveletCoopRenderer.updateCoopSession(payload);
        assertEquals(1, PaveletCoopRenderer.getActiveCoopSessions().size());
        assertEquals("Steve", PaveletCoopRenderer.getActiveCoopSessions().get(builderId).builderName());

        // Remove session
        PaveletCoopRenderer.removeCoopSession(builderId);
        assertTrue(PaveletCoopRenderer.getActiveCoopSessions().isEmpty());
    }

    @Test
    @DisplayName("PaveletCoopRenderer should clear all sessions")
    void testPaveletCoopRendererClear() {
        UUID builder1 = UUID.randomUUID();
        UUID builder2 = UUID.randomUUID();

        PaveletCoopRenderer.updateCoopSession(new SyncCoopWaypointsPayload(builder1, "Builder1", List.of(new BlockPos(0, 64, 0)), 2, null, false));
        PaveletCoopRenderer.updateCoopSession(new SyncCoopWaypointsPayload(builder2, "Builder2", List.of(new BlockPos(5, 64, 5)), 2, null, false));
        assertEquals(2, PaveletCoopRenderer.getActiveCoopSessions().size());

        PaveletCoopRenderer.clearCoopSessions();
        assertTrue(PaveletCoopRenderer.getActiveCoopSessions().isEmpty());
    }

    @Test
    @DisplayName("PaveletCoopRenderer formats plotting and active building route labels with fallback for blank names")
    void testFormatRouteLabel() {
        assertEquals("Alex's Route", PaveletCoopRenderer.formatRouteLabel("Alex"));
        assertEquals("Builder's Route", PaveletCoopRenderer.formatRouteLabel(""));
        assertEquals("Builder's Route", PaveletCoopRenderer.formatRouteLabel(null));
        assertEquals("Alex's Route (Building)", PaveletCoopRenderer.formatRouteLabel("Alex", true));
        assertEquals("Builder's Route (Building)", PaveletCoopRenderer.formatRouteLabel("", true));
    }

    @Test
    @DisplayName("PaveletCoopRenderer transitions a session from plotting to active building and refreshes TTL")
    void testCoopTransitionPlottingToBuilding() {
        UUID builderId = UUID.randomUUID();
        long t0 = 500_000L;
        List<BlockPos> wps = List.of(new BlockPos(0, 64, 0), new BlockPos(12, 64, 0));

        PaveletCoopRenderer.updateCoopSession(
                new SyncCoopWaypointsPayload(builderId, "Alex", wps, 2, null, false, false),
                t0
        );
        assertFalse(PaveletCoopRenderer.getActiveCoopSessions().get(builderId).building());

        // Transition to building = true at t0 + 110s -> refreshes TTL so it is not pruned at t0 + 130s
        PaveletCoopRenderer.updateCoopSession(
                new SyncCoopWaypointsPayload(builderId, "Alex", wps, 2, null, false, true),
                t0 + 110_000L
        );
        assertTrue(PaveletCoopRenderer.getActiveCoopSessions().get(builderId).building());
        assertEquals(0, PaveletCoopRenderer.pruneExpiredSessions(t0 + 130_000L));
        assertTrue(PaveletCoopRenderer.getActiveCoopSessions().containsKey(builderId));
    }

    @Test
    @DisplayName("Vanilla client hint gate fires once per session only for non-Pavelet clients and resets on disconnect")
    void testVanillaClientHintOncePerSession() {
        UUID vanillaId = UUID.randomUUID();
        UUID moddedId = UUID.randomUUID();
        try {
            // Pavelet client never receives the vanilla install tip
            assertFalse(com.pavelet.server.interaction.ServerInteractionHandler.shouldSendVanillaClientHint(true, moddedId));

            // Vanilla client receives the tip once per session
            assertTrue(com.pavelet.server.interaction.ServerInteractionHandler.shouldSendVanillaClientHint(false, vanillaId));
            assertFalse(com.pavelet.server.interaction.ServerInteractionHandler.shouldSendVanillaClientHint(false, vanillaId));

            // After disconnect cleanup, rejoining in a new session can show the tip once again
            com.pavelet.server.interaction.ServerInteractionHandler.removePlayer(vanillaId);
            assertTrue(com.pavelet.server.interaction.ServerInteractionHandler.shouldSendVanillaClientHint(false, vanillaId));
        } finally {
            com.pavelet.server.interaction.ServerInteractionHandler.removePlayer(vanillaId);
            com.pavelet.server.interaction.ServerInteractionHandler.removePlayer(moddedId);
        }
    }

    @Test
    @DisplayName("Server Shift+LMB attack cancel applies only to Pavelet clients and never blocks Vanilla crouch-digging")
    void testShiftAttackCancelOnlyForPaveletClients() {
        assertTrue(com.pavelet.server.interaction.ServerInteractionHandler.shouldCancelShiftAttackBlock(true));
        assertFalse(com.pavelet.server.interaction.ServerInteractionHandler.shouldCancelShiftAttackBlock(false));
    }

    @Test
    @DisplayName("ServerCoopBroadcastHelper applies adaptive team filtering and range checks")
    void testAdaptiveCoopRecipientEligibility() {
        double inRangeSq = 20.0 * 20.0;
        double outOfRangeSq = 60.0 * 60.0;

        // Same player or out of range is never eligible
        assertFalse(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(true, 0.0, false, false, false));
        assertFalse(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(false, outOfRangeSq, false, false, false));

        // Teamless builder broadcasts to all nearby players
        assertTrue(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(false, inRangeSq, false, false, false));

        // Teamed builder broadcasts active updates only to allied teammates
        assertTrue(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(false, inRangeSq, true, true, false));
        assertFalse(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(false, inRangeSq, true, false, false));

        // Clear broadcasts reach nearby non-allies to prevent stale previews after team swaps
        assertTrue(com.pavelet.server.interaction.ServerCoopBroadcastHelper.isEligibleCoopRecipient(false, inRangeSq, true, false, true));
    }

    @Test
    @DisplayName("PaveletCoopRenderer auto-prunes stale co-op sessions exceeding TTL while keeping fresh ones")
    void testCoopSessionTtlExpiration() {
        UUID staleBuilder = UUID.randomUUID();
        UUID freshBuilder = UUID.randomUUID();
        long t0 = 1_000_000L;

        PaveletCoopRenderer.updateCoopSession(
                new SyncCoopWaypointsPayload(staleBuilder, "Stale", List.of(new BlockPos(0, 64, 0), new BlockPos(6, 64, 0)), 2, null, false),
                t0
        );
        PaveletCoopRenderer.updateCoopSession(
                new SyncCoopWaypointsPayload(freshBuilder, "Fresh", List.of(new BlockPos(10, 64, 0), new BlockPos(16, 64, 0)), 2, null, false),
                t0 + PaveletCoopRenderer.COOP_SESSION_TTL_MS - 5_000L
        );

        int pruned = PaveletCoopRenderer.pruneExpiredSessions(t0 + PaveletCoopRenderer.COOP_SESSION_TTL_MS + 1_000L);
        assertEquals(1, pruned);
        assertFalse(PaveletCoopRenderer.getActiveCoopSessions().containsKey(staleBuilder));
        assertTrue(PaveletCoopRenderer.getActiveCoopSessions().containsKey(freshBuilder));
    }

    @Test
    @DisplayName("computeRevokedViewers identifies viewers dropped after team/range changes and ActiveBuildRoute tracks dimension")
    void testRevokedViewersAndDimensionRoute() {
        UUID viewerStayed = UUID.randomUUID();
        UUID viewerSwitchedTeam = UUID.randomUUID();
        UUID viewerWalkedAway = UUID.randomUUID();
        UUID viewerJoined = UUID.randomUUID();

        var prev = java.util.Set.of(viewerStayed, viewerSwitchedTeam, viewerWalkedAway);
        var current = java.util.Set.of(viewerStayed, viewerJoined);

        var revoked = com.pavelet.server.interaction.ServerCoopBroadcastHelper.computeRevokedViewers(prev, current);
        assertEquals(java.util.Set.of(viewerSwitchedTeam, viewerWalkedAway), revoked);
        assertTrue(com.pavelet.server.interaction.ServerCoopBroadcastHelper.computeRevokedViewers(java.util.Set.of(), current).isEmpty());

        var overworldRoute = new com.pavelet.server.interaction.ServerCoopBroadcastHelper.ActiveBuildRoute(
                List.of(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0)),
                3,
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                net.minecraft.world.level.Level.OVERWORLD
        );
        assertEquals(net.minecraft.world.level.Level.OVERWORLD, overworldRoute.dimension());

        var legacyRoute = new com.pavelet.server.interaction.ServerCoopBroadcastHelper.ActiveBuildRoute(
                List.of(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0)),
                3,
                null
        );
        assertNull(legacyRoute.dimension());
    }
}
