package com.pavelet.server;

import com.pavelet.config.PaveletConfig;
import com.pavelet.server.session.ServerWaypointSession;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ServerWaypointSessionTest {

    private ServerWaypointSession session;

    @BeforeEach
    void setUp() {
        session = new ServerWaypointSession();
        ServerWaypointSession.clearAll();
    }

    @Test
    @DisplayName("Initial session is empty")
    void testInitialSessionEmpty() {
        assertThat(session.isEmpty()).isTrue();
        assertThat(session.size()).isEqualTo(0);
        assertThat(session.getWaypoints()).isEmpty();
    }

    @Test
    @DisplayName("addWaypoint accepts first node unconditionally")
    void testAddFirstWaypoint() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        boolean added = session.addWaypoint(p1);

        assertThat(added).isTrue();
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.getWaypoints()).containsExactly(p1);
    }

    @Test
    @DisplayName("addWaypoint rejects nodes closer than 1.5 blocks to previous node")
    void testAddWaypointMinDistance() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        session.addWaypoint(p1);

        // Distance 1.0 block (< 1.5) -> should be rejected
        BlockPos tooClose = new BlockPos(10, 64, 11);
        boolean addedTooClose = session.addWaypoint(tooClose);
        assertThat(addedTooClose).isFalse();
        assertThat(session.size()).isEqualTo(1);

        // Distance 2.0 blocks (>= 1.5) -> should be accepted
        BlockPos validPos = new BlockPos(10, 64, 12);
        boolean addedValid = session.addWaypoint(validPos);
        assertThat(addedValid).isTrue();
        assertThat(session.size()).isEqualTo(2);
        assertThat(session.getWaypoints()).containsExactly(p1, validPos);
    }

    @Test
    @DisplayName("undoWaypoint removes and returns the most recent node")
    void testUndoWaypoint() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        BlockPos p2 = new BlockPos(15, 64, 10);
        session.addWaypoint(p1);
        session.addWaypoint(p2);

        Optional<BlockPos> undone = session.undoWaypoint();
        assertThat(undone).isPresent().contains(p2);
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.getWaypoints()).containsExactly(p1);

        Optional<BlockPos> undoneFirst = session.undoWaypoint();
        assertThat(undoneFirst).isPresent().contains(p1);
        assertThat(session.isEmpty()).isTrue();

        Optional<BlockPos> undoneEmpty = session.undoWaypoint();
        assertThat(undoneEmpty).isEmpty();
    }

    @Test
    @DisplayName("clearWaypoints removes all nodes from session")
    void testClearWaypoints() {
        session.addWaypoint(new BlockPos(10, 64, 10));
        session.addWaypoint(new BlockPos(20, 64, 10));
        assertThat(session.size()).isEqualTo(2);

        session.clearWaypoints();
        assertThat(session.isEmpty()).isTrue();
        assertThat(session.getWaypoints()).isEmpty();
    }

    @Test
    @DisplayName("ServerWaypointSession manages isolated sessions per player UUID")
    void testPlayerSessionManager() {
        UUID player1 = UUID.randomUUID();
        UUID player2 = UUID.randomUUID();

        ServerWaypointSession s1 = ServerWaypointSession.getSession(player1);
        ServerWaypointSession s2 = ServerWaypointSession.getSession(player2);

        assertThat(s1).isNotNull();
        assertThat(s2).isNotNull();
        assertThat(s1).isNotSameAs(s2);

        s1.addWaypoint(new BlockPos(5, 64, 5));
        assertThat(s1.size()).isEqualTo(1);
        assertThat(s2.size()).isEqualTo(0);

        ServerWaypointSession.removeSession(player1);
        ServerWaypointSession s1New = ServerWaypointSession.getSession(player1);
        assertThat(s1New.isEmpty()).isTrue();
    }

    @Test
    @DisplayName("redoWaypoint restores previously undone waypoints and clears on new add")
    void testRedoWaypoint() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        BlockPos p2 = new BlockPos(15, 64, 10);
        session.addWaypoint(p1);
        session.addWaypoint(p2);

        assertThat(session.canRedo()).isFalse();
        assertThat(session.getRedoCount()).isEqualTo(0);

        // Undo p2
        Optional<BlockPos> undone = session.undoWaypoint();
        assertThat(undone).isPresent().contains(p2);
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.canRedo()).isTrue();
        assertThat(session.getRedoCount()).isEqualTo(1);

        // Redo p2
        Optional<BlockPos> redone = session.redoWaypoint();
        assertThat(redone).isPresent().contains(p2);
        assertThat(session.size()).isEqualTo(2);
        assertThat(session.getWaypoints()).containsExactly(p1, p2);
        assertThat(session.canRedo()).isFalse();

        // Undo p2 and p1
        session.undoWaypoint();
        session.undoWaypoint();
        assertThat(session.getRedoCount()).isEqualTo(2);

        // Adding a new waypoint clears redo stack
        BlockPos p3 = new BlockPos(20, 64, 10);
        session.addWaypoint(p3);
        assertThat(session.canRedo()).isFalse();
        assertThat(session.getRedoCount()).isEqualTo(0);
    }

    @Test
    @DisplayName("addWaypoint rejects nodes beyond MAX_WAYPOINTS capacity")
    void testAddWaypointMaxCapacity() {
        for (int i = 0; i < ServerWaypointSession.MAX_WAYPOINTS; i++) {
            boolean added = session.addWaypoint(new BlockPos(i * 2, 64, 0));
            assertThat(added).isTrue();
        }
        assertThat(session.size()).isEqualTo(ServerWaypointSession.MAX_WAYPOINTS);

        // Attempting to add 101st waypoint should be rejected
        boolean rejected = session.addWaypoint(new BlockPos(ServerWaypointSession.MAX_WAYPOINTS * 2, 64, 0));
        assertThat(rejected).isFalse();
        assertThat(session.size()).isEqualTo(ServerWaypointSession.MAX_WAYPOINTS);
    }

    @Test
    @DisplayName("addWaypoint rejects segment longer than configured maxSegmentLength")
    void testAddWaypointEnforcesMaxSegmentLength() {
        PaveletConfig config = PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 10;
            config.maxTotalPathLength = 512;

            assertThat(session.addWaypointWithStatus(new BlockPos(0, 64, 0)))
                    .isEqualTo(ServerWaypointSession.AddWaypointStatus.ADDED);
            assertThat(session.addWaypointWithStatus(new BlockPos(15, 64, 0)))
                    .isEqualTo(ServerWaypointSession.AddWaypointStatus.SEGMENT_TOO_LONG);
            assertThat(session.size()).isEqualTo(1);

            assertThat(session.addWaypointWithStatus(new BlockPos(10, 64, 0)))
                    .isEqualTo(ServerWaypointSession.AddWaypointStatus.ADDED);
            assertThat(session.size()).isEqualTo(2);
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }

    @Test
    @DisplayName("addWaypoint rejects waypoints exceeding configured maxTotalPathLength")
    void testAddWaypointEnforcesMaxTotalPathLength() {
        PaveletConfig config = PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 20;
            config.maxTotalPathLength = 25;

            assertThat(session.addWaypoint(new BlockPos(0, 64, 0))).isTrue();
            assertThat(session.addWaypoint(new BlockPos(15, 64, 0))).isTrue();
            // Adding 15 more blocks = 30 > 25 total -> rejected
            assertThat(session.addWaypointWithStatus(new BlockPos(30, 64, 0)))
                    .isEqualTo(ServerWaypointSession.AddWaypointStatus.TOTAL_LENGTH_EXCEEDED);
            assertThat(session.size()).isEqualTo(2);

            // Adding 10 more blocks = 25 <= 25 total -> accepted
            assertThat(session.addWaypointWithStatus(new BlockPos(25, 64, 0)))
                    .isEqualTo(ServerWaypointSession.AddWaypointStatus.ADDED);
            assertThat(session.size()).isEqualTo(3);
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }

    @Test
    @DisplayName("redoWaypoint rejects undone node if config maxSegmentLength was lowered")
    void testRedoWaypointRespectsLoweredLimits() {
        PaveletConfig config = PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 50;
            config.maxTotalPathLength = 512;

            session.addWaypoint(new BlockPos(0, 64, 0));
            session.addWaypoint(new BlockPos(20, 64, 0));
            session.undoWaypoint();

            config.maxSegmentLength = 10;
            assertThat(session.redoWaypoint()).isEmpty();
            assertThat(session.size()).isEqualTo(1);
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }
}
