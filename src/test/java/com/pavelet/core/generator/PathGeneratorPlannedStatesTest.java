package com.pavelet.core.generator;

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

public class PathGeneratorPlannedStatesTest {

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
        // Populate flat ground
        for (int x = -10; x <= 20; x++) {
            for (int z = -10; z <= 20; z++) {
                world.setBlockState(new BlockPos(x, 63, z), Blocks.DIRT.defaultBlockState());
                world.setBlockState(new BlockPos(x, 64, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }

        testPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test_preset"),
                1,
                "Test Preset",
                "preset.pavelet.test",
                12345L,
                3,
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
    }

    @Test
    @DisplayName("computePlannedBlockStates returns non-empty map with valid block states for valid waypoints")
    void testComputePlannedBlockStates() {
        List<BlockPos> waypoints = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(5, 64, 5),
                new BlockPos(10, 64, 10)
        );

        Map<BlockPos, BlockState> result = PathGenerator.computePlannedBlockStates(world, waypoints, testPreset, 2);

        assertThat(result).isNotEmpty();
        for (Map.Entry<BlockPos, BlockState> entry : result.entrySet()) {
            assertThat(entry.getKey()).isNotNull();
            assertThat(entry.getValue()).isNotNull();
            assertThat(entry.getValue().getBlock()).isIn(Blocks.DIRT_PATH, Blocks.COBBLESTONE, Blocks.DIRT);
        }
    }

    @Test
    @DisplayName("computePlannedBlockStates returns empty map when inputs are invalid")
    void testComputePlannedBlockStatesEmpty() {
        assertThat(PathGenerator.computePlannedBlockStates(null, List.of(), testPreset, 2)).isEmpty();
        assertThat(PathGenerator.computePlannedBlockStates(world, null, testPreset, 2)).isEmpty();
        assertThat(PathGenerator.computePlannedBlockStates(world, List.of(new BlockPos(0, 64, 0)), testPreset, 2)).isEmpty();
        assertThat(PathGenerator.computePlannedBlockStates(world, List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 1)), null, 2)).isEmpty();
        assertThat(PathGenerator.computePlannedBlockStates(world, List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 1)), testPreset, 0)).isEmpty();
    }
}
