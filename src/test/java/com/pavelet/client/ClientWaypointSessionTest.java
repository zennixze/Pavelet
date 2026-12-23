package com.pavelet.client;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.scanner.TestWorld;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientWaypointSessionTest {

    private ClientWaypointSession session;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        session = ClientWaypointSession.getInstance();
        session.clear();
    }

    @Test
    @DisplayName("Singleton instance is non-null and persistent")
    void testSingletonInstance() {
        ClientWaypointSession instance1 = ClientWaypointSession.getInstance();
        ClientWaypointSession instance2 = ClientWaypointSession.getInstance();
        assertThat(instance1).isNotNull().isSameAs(instance2);
    }

    @Test
    @DisplayName("Initial session is empty and has no active spline")
    void testInitialSessionState() {
        assertThat(session.isEmpty()).isTrue();
        assertThat(session.size()).isEqualTo(0);
        assertThat(session.getWaypoints()).isEmpty();
        assertThat(session.hasSpline()).isFalse();
        assertThat(session.getActiveSpline()).isNull();
    }

    @Test
    @DisplayName("Adding one waypoint does not form a spline")
    void testAddSingleWaypoint() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        session.addWaypoint(p1);

        assertThat(session.isEmpty()).isFalse();
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.getWaypoints()).containsExactly(p1);
        assertThat(session.hasSpline()).isFalse();
        assertThat(session.getActiveSpline()).isNull();
    }

    @Test
    @DisplayName("Adding two waypoints computes and caches active CatmullRomSpline")
    void testAddTwoWaypointsFormsSpline() {
        BlockPos p1 = new BlockPos(10, 64, 10);
        BlockPos p2 = new BlockPos(20, 65, 20);

        session.addWaypoint(p1);
        session.addWaypoint(p2);

        assertThat(session.size()).isEqualTo(2);
        assertThat(session.hasSpline()).isTrue();
        CatmullRomSpline spline = session.getActiveSpline();
        assertThat(spline).isNotNull();
        assertThat(spline.getSegmentCount()).isEqualTo(1);
        assertThat(spline.getControlPoints()).hasSize(2);
    }

    @Test
    @DisplayName("Adding multiple waypoints updates the cached spline")
    void testAddMultipleWaypoints() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(10, 64, 10);
        BlockPos p3 = new BlockPos(20, 64, 20);

        session.addWaypoint(p1);
        session.addWaypoint(p2);
        session.addWaypoint(p3);

        assertThat(session.size()).isEqualTo(3);
        assertThat(session.hasSpline()).isTrue();
        CatmullRomSpline spline = session.getActiveSpline();
        assertThat(spline).isNotNull();
        assertThat(spline.getSegmentCount()).isEqualTo(2);
        assertThat(session.getWaypoints()).containsExactly(p1, p2, p3);
    }

    @Test
    @DisplayName("undoWaypoint removes the latest node and updates spline cache")
    void testUndoWaypoint() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(10, 64, 10);
        BlockPos p3 = new BlockPos(20, 64, 20);

        session.addWaypoint(p1);
        session.addWaypoint(p2);
        session.addWaypoint(p3);

        Optional<BlockPos> undone = session.undoWaypoint();
        assertThat(undone).isPresent().contains(p3);
        assertThat(session.size()).isEqualTo(2);
        assertThat(session.hasSpline()).isTrue();
        assertThat(session.getActiveSpline().getSegmentCount()).isEqualTo(1);

        Optional<BlockPos> undone2 = session.undoWaypoint();
        assertThat(undone2).isPresent().contains(p2);
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.hasSpline()).isFalse();
        assertThat(session.getActiveSpline()).isNull();

        Optional<BlockPos> undone3 = session.undoWaypoint();
        assertThat(undone3).isPresent().contains(p1);
        assertThat(session.isEmpty()).isTrue();

        Optional<BlockPos> undone4 = session.undoWaypoint();
        assertThat(undone4).isEmpty();
    }

    @Test
    @DisplayName("clear removes all waypoints and invalidates spline")
    void testClearSession() {
        session.addWaypoint(new BlockPos(1, 64, 1));
        session.addWaypoint(new BlockPos(5, 64, 5));
        assertThat(session.hasSpline()).isTrue();

        session.clear();
        assertThat(session.isEmpty()).isTrue();
        assertThat(session.hasSpline()).isFalse();
        assertThat(session.getActiveSpline()).isNull();
    }

    @Test
    @DisplayName("setWaypoints updates session state in bulk")
    void testSetWaypoints() {
        List<BlockPos> points = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(10, 64, 10),
                new BlockPos(20, 64, 20)
        );

        session.setWaypoints(points);
        assertThat(session.size()).isEqualTo(3);
        assertThat(session.hasSpline()).isTrue();
        assertThat(session.getWaypoints()).containsExactlyElementsOf(points);
    }

    @Test
    @DisplayName("getWaypoints returns unmodifiable list snapshot")
    void testGetWaypointsImmutability() {
        session.addWaypoint(new BlockPos(1, 64, 1));
        List<BlockPos> list = session.getWaypoints();

        assertThatThrownBy(() -> list.add(new BlockPos(2, 64, 2)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("redoWaypoint restores previously undone waypoints")
    void testRedoWaypoint() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(10, 64, 10);
        session.addWaypoint(p1);
        session.addWaypoint(p2);

        session.undoWaypoint();
        assertThat(session.size()).isEqualTo(1);
        assertThat(session.canRedo()).isTrue();
        assertThat(session.getRedoCount()).isEqualTo(1);

        Optional<BlockPos> redone = session.redoWaypoint();
        assertThat(redone).isPresent().contains(p2);
        assertThat(session.size()).isEqualTo(2);
        assertThat(session.canRedo()).isFalse();
    }

    @Test
    @DisplayName("clear resets waypoints, redo stack, and server stencil lock")
    void testClearResetsAllState() {
        session.addWaypoint(new BlockPos(0, 64, 0));
        session.addWaypoint(new BlockPos(10, 64, 10));
        session.undoWaypoint();
        com.pavelet.client.network.PaveletServerState.setStencilLocked(true);

        session.clear();
        assertThat(session.isEmpty()).isTrue();
        assertThat(session.canRedo()).isFalse();
        assertThat(session.getRedoCount()).isEqualTo(0);
        assertThat(com.pavelet.client.network.PaveletServerState.isStencilLocked()).isFalse();
    }

    @Test
    @DisplayName("invalidateCache clears cached planned states without resetting waypoints")
    void testInvalidateCache() {
        session.addWaypoint(new BlockPos(0, 64, 0));
        session.addWaypoint(new BlockPos(10, 64, 10));
        assertThat(session.size()).isEqualTo(2);

        session.invalidateCache();
        assertThat(session.size()).isEqualTo(2);
        assertThat(session.hasSpline()).isTrue();
    }

    @Test
    @DisplayName("invalidateCache preserves frozen locked Blueprint positions when ground is dug to AIR, and setWaypoints(<2) unlocks")
    void testLockedCachePreservationAndSetWaypointsUnlock() {
        TestWorld world = new TestWorld();
        for (int x = -4; x <= 10; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 63, z), Blocks.DIRT.defaultBlockState());
                world.setBlockState(new BlockPos(x, 64, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        PathPreset preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "lock_cache_test"),
                1, "Lock Cache Test", "preset.pavelet.test", 7L, 1, 0.1, 0.0,
                "#c:soils", Identifier.fromNamespaceAndPath("minecraft", "dirt"), true, true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 1.0, PlacementZone.ANY))
        );

        try {
            session.addWaypoint(new BlockPos(0, 64, 0));
            session.addWaypoint(new BlockPos(6, 64, 0));
            var initialPlanned = session.getOrComputePlannedStates(world, preset, 1);
            BlockPos samplePos = new BlockPos(3, 64, 0);
            assertThat(initialPlanned).containsKey(samplePos);

            // Lock Blueprint stencil, dig out a ground block to AIR, and save settings (invalidateCache)
            PaveletServerState.setStencilLocked(true);
            world.setBlockState(samplePos, Blocks.AIR.defaultBlockState());
            session.invalidateCache();

            // Frozen planned coordinates must stay at y=64 (not re-scanned down to y=63)
            var afterSavePlanned = session.getOrComputePlannedStates(world, preset, 1);
            assertThat(afterSavePlanned).containsKey(samplePos);
            assertThat(afterSavePlanned).doesNotContainKey(samplePos.below());

            // Syncing fewer than 2 waypoints must unlock the stencil automatically
            session.setWaypoints(List.of(new BlockPos(0, 64, 0)));
            assertThat(PaveletServerState.isStencilLocked()).isFalse();
        } finally {
            PaveletServerState.setStencilLocked(false);
            session.clear();
        }
    }
}
