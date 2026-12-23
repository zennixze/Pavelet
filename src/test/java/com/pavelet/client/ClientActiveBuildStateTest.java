package com.pavelet.client;

import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import com.pavelet.scanner.TestWorld;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ClientActiveBuildStateTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PathPresetManager.init();
    }

    @BeforeEach
    void setUp() {
        ClientActiveBuildState.getInstance().clear();
    }

    @AfterEach
    void tearDown() {
        ClientActiveBuildState.getInstance().clear();
    }

    @Test
    @DisplayName("ClientActiveBuildState activates on sync, computes cached spline and planned states, and resets on clear")
    void testActiveBuildLifecycleAndCaching() {
        ClientActiveBuildState state = ClientActiveBuildState.getInstance();
        assertThat(state.isActive()).isFalse();

        List<BlockPos> waypoints = List.of(new BlockPos(0, 64, 0), new BlockPos(8, 64, 0));
        Identifier presetId = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        state.update(new SyncActiveBuildPayload(waypoints, 2, presetId, true));

        assertThat(state.isActive()).isTrue();
        assertThat(state.getWaypoints()).containsExactlyElementsOf(waypoints);
        assertThat(state.getRadius()).isEqualTo(2);
        assertThat(state.getPresetId()).isEqualTo(presetId);

        var samples = state.getOrComputeRenderSamples(0.5);
        assertThat(samples).isNotEmpty();
        assertThat(state.getOrComputeRenderSamples(0.5)).isSameAs(samples);

        TestWorld world = new TestWorld();
        for (int x = -4; x <= 12; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 64, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        PathPreset preset = PathPresetManager.getPreset(presetId);
        assertThat(preset).isNotNull();

        Map<BlockPos, BlockState> planned = state.getOrComputePlannedStates(world, preset);
        assertThat(planned).isNotEmpty();
        assertThat(state.getOrComputePlannedStates(world, preset)).isSameAs(planned);

        state.invalidateCache();
        assertThat(state.getOrComputePlannedStates(world, preset)).isNotSameAs(planned);

        state.update(SyncActiveBuildPayload.clear());
        assertThat(state.isActive()).isFalse();
        assertThat(state.getWaypoints()).isEmpty();
        assertThat(state.getOrComputeRenderSamples(0.5)).isEmpty();
    }
}
