package com.pavelet.core.scanner;

import com.pavelet.data.tag.PaveletTags;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Handles detection and clearing of overhead vegetation, snow, and multi-block plants.
 */
public final class FoliageClearer {

    private FoliageClearer() {
        // Utility class
    }

    /**
     * Checks if a given block state is considered replaceable vegetation or foliage.
     * Explicitly excludes fluids (water, lava, bubble columns) and technical light blocks.
     */
    public static boolean isReplaceableFoliage(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        if (!state.getFluidState().isEmpty() || state.is(Blocks.LIGHT) || state.is(Blocks.BUBBLE_COLUMN)) {
            return false;
        }
        if (state.canBeReplaced()) {
            return true;
        }
        try {
            if (state.is(PaveletTags.REPLACEABLE_FOLIAGE)) {
                return true;
            }
        } catch (Exception ignored) {
            // Unbound dynamic tag fallback
        }
        if (state.is(BlockTags.REPLACEABLE) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SNOW)) {
            return true;
        }
        return state.getBlock() instanceof DoublePlantBlock;
    }

    /**
     * Inspects positions directly above ground level (Y+1 and Y+2) to identify foliage to clear,
     * expanding double-tall plants if either half is detected.
     */
    public static List<BlockPos> collectFoliageToClear(LevelReader world, BlockPos groundPos) {
        if (world == null || groundPos == null) {
            return List.of();
        }

        Set<BlockPos> foliageSet = new LinkedHashSet<>();
        BlockPos y1 = groundPos.above(1);
        BlockPos y2 = groundPos.above(2);

        inspectAndCollect(world, y1, groundPos, foliageSet);
        inspectAndCollect(world, y2, groundPos, foliageSet);

        return List.copyOf(foliageSet);
    }

    private static void inspectAndCollect(LevelReader world, BlockPos pos, BlockPos groundPos, Set<BlockPos> foliageSet) {
        BlockState state = world.getBlockState(pos);
        if (isReplaceableFoliage(state)) {
            foliageSet.add(pos);
            if (state.getBlock() instanceof DoublePlantBlock && state.hasProperty(DoublePlantBlock.HALF)) {
                DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
                if (half == DoubleBlockHalf.LOWER) {
                    BlockPos upper = pos.above();
                    BlockState upperState = world.getBlockState(upper);
                    if (upperState.getBlock() instanceof DoublePlantBlock) {
                        foliageSet.add(upper);
                    }
                } else if (half == DoubleBlockHalf.UPPER) {
                    BlockPos lower = pos.below();
                    if (lower.getY() > groundPos.getY()) {
                        BlockState lowerState = world.getBlockState(lower);
                        if (lowerState.getBlock() instanceof DoublePlantBlock) {
                            foliageSet.add(lower);
                        }
                    }
                }
            }
        }
    }

    /**
     * Safely removes foliage blocks from the world, optionally dropping items.
     */
    public static void clearFoliage(LevelAccessor world, List<BlockPos> foliagePositions, boolean dropItems) {
        if (world == null || foliagePositions == null || foliagePositions.isEmpty()) {
            return;
        }

        for (BlockPos pos : foliagePositions) {
            if (pos != null) {
                world.destroyBlock(pos, dropItems);
            }
        }
    }
}
