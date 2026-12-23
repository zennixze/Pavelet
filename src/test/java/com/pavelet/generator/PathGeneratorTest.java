package com.pavelet.generator;

import com.pavelet.core.generator.PathGenerator;
import com.pavelet.core.generator.PathPlanResult;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.scanner.TestWorld;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PathGeneratorTest {

    private TestWorld world;
    private PathPreset preset;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        world = new TestWorld();
        preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test_dirt"),
                1,
                "Test Dirt",
                "preset.pavelet.test_dirt",
                12345L,
                2,
                0.15,
                0.40,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 50),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "coarse_dirt"), 50)
                )
        );
    }

    @Test
    @DisplayName("planSplinePath succeeds in creative mode and builds valid task")
    void testPlanSplinePathCreative() {
        // Setup ground along spline
        for (int x = 0; x <= 20; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 64, z), Blocks.DIRT.defaultBlockState());
            }
        }

        List<BlockPos> waypoints = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(10, 64, 2),
                new BlockPos(20, 64, 0)
        );

        UUID playerId = UUID.randomUUID();
        PathPlanResult result = PathGenerator.planSplinePath(world, (SimpleContainer) null, playerId, waypoints, preset, 1, true);

        assertThat(result.success()).isTrue();
        assertThat(result.task()).isNotNull();
        assertThat(result.task().getTotalBlocks()).isGreaterThan(0);
        assertThat(result.task().isCreative()).isTrue();
    }

    @Test
    @DisplayName("planSplinePath fails in survival mode when materials are insufficient")
    void testPlanSplinePathInsufficientMaterials() {
        for (int x = 0; x <= 20; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 64, z), Blocks.DIRT.defaultBlockState());
            }
        }

        List<BlockPos> waypoints = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(10, 64, 2),
                new BlockPos(20, 64, 0)
        );

        SimpleContainer emptyInventory = new SimpleContainer(36);
        UUID playerId = UUID.randomUUID();

        PathPlanResult result = PathGenerator.planSplinePath(world, emptyInventory, playerId, waypoints, preset, 1, false);

        assertThat(result.success()).isFalse();
        assertThat(result.validationResult()).isNotNull();
        assertThat(result.validationResult().passed()).isFalse();
        assertThat(result.task()).isNull();
    }

    @Test
    @DisplayName("planSplinePath successfully generates path going up a steep hill from Y=64 to Y=84")
    void testPlanSplinePathUpSteepHill() {
        for (int x = 0; x <= 20; x++) {
            int y = 64 + x; // slope rising 1 block per X up to Y=84
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, y, z), Blocks.DIRT.defaultBlockState());
            }
        }

        List<BlockPos> waypoints = List.of(
                new BlockPos(0, 64, 0),
                new BlockPos(10, 74, 0),
                new BlockPos(20, 84, 0)
        );

        UUID playerId = UUID.randomUUID();
        PathPlanResult result = PathGenerator.planSplinePath(world, (SimpleContainer) null, playerId, waypoints, preset, 1, true);

        assertThat(result.success()).isTrue();
        assertThat(result.task()).isNotNull();
        boolean hasTopBlocks = result.task().getPlannedGroundPositions().stream().anyMatch(p -> p.getY() >= 80);
        assertThat(hasTopBlocks).isTrue();
    }

    @Test
    @DisplayName("protectCoreZone preserves existing CORE palette block from edge overwrite")
    void testCoreZoneProtection() {
        PathPreset zonedPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "zoned_preset"),
                1,
                "Zoned Preset",
                "preset.pavelet.zoned",
                12345L,
                2,
                0.0,
                0.0,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, com.pavelet.data.preset.PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "gravel"), 100.0, com.pavelet.data.preset.PlacementZone.EDGE)
                )
        );

        BlockPos center = new BlockPos(5, 64, 0);
        world.setBlockState(center, Blocks.COBBLESTONE.defaultBlockState());

        List<BlockPos> waypoints = List.of(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0));

        com.pavelet.config.PaveletConfig.getInstance().protectCoreZone = true;
        try {
            var planned = PathGenerator.computePlannedBlockStates(world, waypoints, zonedPreset, 2);
            assertThat(planned.get(center)).isEqualTo(Blocks.COBBLESTONE.defaultBlockState());
        } finally {
            com.pavelet.config.PaveletConfig.getInstance().protectCoreZone = true;
        }
    }

    @Test
    @DisplayName("planSplinePath fails when any segment exceeds maxSegmentLength")
    void testPlanSplinePathRejectsSegmentExceedingConfigLimit() {
        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 10;
            config.maxTotalPathLength = 512;

            List<BlockPos> waypoints = List.of(
                    new BlockPos(0, 64, 0),
                    new BlockPos(15, 64, 0)
            );
            PathPlanResult result = PathGenerator.planSplinePath(world, (SimpleContainer) null, UUID.randomUUID(), waypoints, preset, 1, true);
            assertThat(result.success()).isFalse();
            assertThat(result.errorMessage()).contains("Segment length");
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }

    @Test
    @DisplayName("planSplinePath fails when cumulative length exceeds maxTotalPathLength")
    void testPlanSplinePathRejectsTotalLengthExceedingConfigLimit() {
        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 15;
            config.maxTotalPathLength = 20;

            List<BlockPos> waypoints = List.of(
                    new BlockPos(0, 64, 0),
                    new BlockPos(12, 64, 0),
                    new BlockPos(24, 64, 0)
            );
            PathPlanResult result = PathGenerator.planSplinePath(world, (SimpleContainer) null, UUID.randomUUID(), waypoints, preset, 1, true);
            assertThat(result.success()).isFalse();
            assertThat(result.errorMessage()).contains("Total path length");
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }

    @Test
    @DisplayName("planSplinePath enforces tool durability even when requireMaterialsInSurvival is false")
    void testToolDurabilityCheckedIndependentlyOfRequireMaterials() {
        for (int x = -2; x <= 12; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 64, z), Blocks.DIRT.defaultBlockState());
            }
        }
        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        boolean origMat = config.requireMaterialsInSurvival;
        boolean origDur = config.consumeToolDurability;
        try {
            config.requireMaterialsInSurvival = false;
            config.consumeToolDurability = true;

            SimpleContainer emptyInv = new SimpleContainer(36);
            List<BlockPos> waypoints = List.of(new BlockPos(0, 64, 0), new BlockPos(8, 64, 0));

            PathPlanResult result = PathGenerator.planSplinePath(world, emptyInv, UUID.randomUUID(), waypoints, preset, 1, false);
            assertThat(result.success()).isFalse();
            assertThat(result.durabilityValidation()).isNotNull();
            assertThat(result.durabilityValidation().passed()).isFalse();
        } finally {
            config.requireMaterialsInSurvival = origMat;
            config.consumeToolDurability = origDur;
        }
    }

    @Test
    @DisplayName("planSplinePath rejects non-item/fluid target presets in Survival mode")
    void testPlanSplinePathRejectsFluidPresetInSurvival() {
        for (int x = -2; x <= 10; x++) {
            for (int z = -4; z <= 4; z++) {
                world.setBlockState(new BlockPos(x, 64, z), Blocks.DIRT.defaultBlockState());
            }
        }
        PathPreset waterPreset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "water_exploit"), 1, "Water Exploit",
                "preset.pavelet.water_exploit", 42L, 1, 0.15, 0.0, "#pavelet:natural_terrains",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"), true, true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "water"), 100.0))
        );
        SimpleContainer inv = new SimpleContainer(36);
        List<BlockPos> waypoints = List.of(new BlockPos(0, 64, 0), new BlockPos(6, 64, 0));

        PathPlanResult result = PathGenerator.planSplinePath(world, inv, UUID.randomUUID(), waypoints, waterPreset, 1, false);
        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).containsIgnoringCase("Survival");
    }
}
