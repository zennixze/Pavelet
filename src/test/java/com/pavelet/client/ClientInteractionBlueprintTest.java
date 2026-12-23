package com.pavelet.client;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.scanner.TestWorld;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class ClientInteractionBlueprintTest {

    private TestWorld world;
    private PathPreset testPreset;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        world = new TestWorld();
        for (int x = -5; x <= 15; x++) {
            for (int z = -5; z <= 15; z++) {
                world.setBlockState(new BlockPos(x, 63, z), Blocks.DIRT.defaultBlockState());
                world.setBlockState(new BlockPos(x, 64, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }

        testPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test_blueprint_preset"),
                1,
                "Test Blueprint Preset",
                "preset.pavelet.test",
                12345L,
                2,
                0.1,
                0.0,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 1.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 1.0, PlacementZone.EDGE)
                )
        );

        ClientWaypointSession.getInstance().clear();
    }

    @Test
    @DisplayName("ClientWaypointSession caches planned block states and clears on session reset")
    void testPlannedStatesCaching() {
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        session.addWaypoint(new BlockPos(0, 64, 0));
        session.addWaypoint(new BlockPos(5, 64, 5));

        Map<BlockPos, BlockState> states1 = session.getOrComputePlannedStates(world, testPreset, 2);
        assertThat(states1).isNotEmpty();

        // Second call should return same cached map
        Map<BlockPos, BlockState> states2 = session.getOrComputePlannedStates(world, testPreset, 2);
        assertThat(states1).isSameAs(states2);

        // Clear session should clear cache and reset stencil lock
        PaveletServerState.setStencilLocked(true);
        session.clear();
        assertThat(session.isEmpty()).isTrue();
        assertThat(PaveletServerState.isStencilLocked()).isFalse();
        assertThat(session.getOrComputePlannedStates(world, testPreset, 2)).isEmpty();
    }

    @Test
    @DisplayName("Planned states cache invalidates when preset content changes with same ID and caches render samples")
    void testPlannedStatesCacheInvalidatesOnContentChangeAndCachesRenderSamples() {
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        session.addWaypoint(new BlockPos(0, 64, 0));
        session.addWaypoint(new BlockPos(6, 64, 0));

        var samples1 = session.getOrComputeRenderSamples(0.5);
        var samples2 = session.getOrComputeRenderSamples(0.5);
        assertThat(samples1).isNotEmpty().isSameAs(samples2);

        Map<BlockPos, BlockState> before = session.getOrComputePlannedStates(world, testPreset, 2);
        // Same ID, different palette (100% gravel)
        PathPreset editedSameId = new PathPreset(
                testPreset.id(), 1, "Edited", testPreset.translationKey(), testPreset.seed(),
                2, 0.1, 0.0, "#c:soils", Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true, true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "gravel"), 100.0, PlacementZone.ANY))
        );
        Map<BlockPos, BlockState> after = session.getOrComputePlannedStates(world, editedSameId, 2);

        assertThat(after).isNotSameAs(before);
        assertThat(after.values()).allMatch(s -> s.is(Blocks.GRAVEL));
    }
}
