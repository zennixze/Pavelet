package com.pavelet.scanner;

import com.pavelet.core.scanner.FoliageClearer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FoliageClearerTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @DisplayName("collectFoliageToClear detects single-block foliage above ground")
    void testCollectSingleFoliage() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(10, 64, 20);

        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.SHORT_GRASS.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.AIR.defaultBlockState());

        List<BlockPos> toClear = FoliageClearer.collectFoliageToClear(world, groundPos);

        assertThat(toClear).containsExactly(groundPos.above(1));
    }

    @Test
    @DisplayName("collectFoliageToClear detects and includes both halves of double-tall plants")
    void testCollectDoubleTallPlant() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(10, 64, 20);

        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(groundPos.above(2), Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));

        List<BlockPos> toClear = FoliageClearer.collectFoliageToClear(world, groundPos);

        assertThat(toClear).containsExactlyInAnyOrder(groundPos.above(1), groundPos.above(2));
    }

    @Test
    @DisplayName("collectFoliageToClear expands upper half if double plant lower half is at Y+2")
    void testCollectDoublePlantAtYPlus2() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(10, 64, 20);

        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.AIR.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.LARGE_FERN.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(groundPos.above(3), Blocks.LARGE_FERN.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));

        List<BlockPos> toClear = FoliageClearer.collectFoliageToClear(world, groundPos);

        assertThat(toClear).containsExactlyInAnyOrder(groundPos.above(2), groundPos.above(3));
    }

    @Test
    @DisplayName("collectFoliageToClear returns empty list when overhead is air or solid non-foliage")
    void testNoFoliageToClear() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(10, 64, 20);

        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.AIR.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.AIR.defaultBlockState());

        List<BlockPos> toClearAir = FoliageClearer.collectFoliageToClear(world, groundPos);
        assertThat(toClearAir).isEmpty();

        // Solid stone should not be collected as foliage
        world.setBlockState(groundPos.above(1), Blocks.STONE.defaultBlockState());
        List<BlockPos> toClearStone = FoliageClearer.collectFoliageToClear(world, groundPos);
        assertThat(toClearStone).isEmpty();
    }

    @Test
    @DisplayName("clearFoliage mutates world and resets foliage blocks to air")
    void testClearFoliageMutatesWorld() {
        TestWorld world = new TestWorld();
        BlockPos pos1 = new BlockPos(5, 65, 5);
        BlockPos pos2 = new BlockPos(5, 66, 5);

        world.setBlockState(pos1, Blocks.SHORT_GRASS.defaultBlockState());
        world.setBlockState(pos2, Blocks.POPPY.defaultBlockState());

        FoliageClearer.clearFoliage(world, List.of(pos1, pos2), false);

        assertThat(world.getBlockState(pos1).isAir()).isTrue();
        assertThat(world.getBlockState(pos2).isAir()).isTrue();
    }

    @Test
    @DisplayName("isReplaceableFoliage and collectFoliageToClear never drain water, lava, light, or bubble columns")
    void testRejectsFluidsLightAndBubbleColumn() {
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.WATER.defaultBlockState())).isFalse();
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.LAVA.defaultBlockState())).isFalse();
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.LIGHT.defaultBlockState())).isFalse();
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.BUBBLE_COLUMN.defaultBlockState())).isFalse();

        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(20, 64, 20);
        world.setBlockState(groundPos, Blocks.DIRT.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.WATER.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.LAVA.defaultBlockState());

        assertThat(FoliageClearer.collectFoliageToClear(world, groundPos)).isEmpty();
    }

    @Test
    @DisplayName("Thin snow layers are cleared as foliage while solid snow blocks are preserved")
    void testClearsSnowLayersButPreservesSolidSnowBlocks() {
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.SNOW.defaultBlockState())).isTrue();
        assertThat(FoliageClearer.isReplaceableFoliage(Blocks.SNOW_BLOCK.defaultBlockState())).isFalse();

        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(30, 64, 30);
        world.setBlockState(groundPos, Blocks.SNOW_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.SNOW.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.SNOW_BLOCK.defaultBlockState());

        assertThat(FoliageClearer.collectFoliageToClear(world, groundPos))
                .containsExactly(groundPos.above(1));
    }
}
