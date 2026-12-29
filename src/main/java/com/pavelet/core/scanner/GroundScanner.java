package com.pavelet.core.scanner;

import com.pavelet.data.preset.PathPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

/**
 * Vertical terrain scanner that finds true ground elevation beneath foliage and snow,
 * evaluates slope elevation deltas, and prepares foliage clearing targets.
 */
public final class GroundScanner {

    public static final int MAX_SCAN_DEPTH = 32;

    private GroundScanner() {
        // Utility class
    }

    /**
     * Scans a vertical column at (x, z) starting relative to referenceY/heightmap downwards up to 32 blocks.
     *
     * @param world      level reader to inspect blocks
     * @param x          column X coordinate
     * @param z          column Z coordinate
     * @param referenceY reference elevation from spline sample points
     * @param preset     path preset defining replaceable ground tags
     * @return ScanResult with ground position, slope steepness, and foliage to clear
     */
    public static ScanResult scanColumn(LevelReader world, int x, int z, int referenceY, PathPreset preset) {
        return scanColumn(world, x, z, referenceY, preset, true);
    }

    /**
     * Scans a vertical column at (x, z) starting relative to referenceY/heightmap downwards up to 32 blocks.
     *
     * @param allowPaletteBlockMatch if false, disables matching arbitrary palette blocks outside {@code replaceableTag}
     *                               (enforced for remote personal presets to protect non-terrain player structures)
     */
    public static ScanResult scanColumn(
            LevelReader world,
            int x,
            int z,
            int referenceY,
            PathPreset preset,
            boolean allowPaletteBlockMatch
    ) {
        if (world == null) {
            return ScanResult.rejected();
        }

        int maxValidY = world.getMaxY() - 1;
        int ceilingY = findOverheadCeilingY(world, x, z, referenceY, 24, preset, allowPaletteBlockMatch);
        int startY;
        if (ceilingY > referenceY) {
            startY = Math.min(ceilingY - 1, Math.min(maxValidY, referenceY + 4));
        } else {
            int topY = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (topY > world.getMinY() && Math.abs(topY - referenceY) <= 16) {
                startY = Math.min(maxValidY, Math.max(topY + 3, referenceY + 4));
            } else {
                startY = Math.min(maxValidY, referenceY + 6);
            }
        }
        int minY = Math.max(world.getMinY(), startY - MAX_SCAN_DEPTH);

        for (int y = startY; y >= minY; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = world.getBlockState(pos);

            if (isMatchPreset(state, preset, allowPaletteBlockMatch)) {
                int deltaY = Math.abs(y - referenceY);
                boolean isSteepSlope = deltaY >= 2;
                List<BlockPos> foliage = FoliageClearer.collectFoliageToClear(world, pos);
                return ScanResult.valid(pos, state, foliage, isSteepSlope);
            }

            if (isDescendable(state)) {
                continue;
            }

            // Hit an unreplaceable block or fluid before finding valid ground
            return ScanResult.rejected(pos);
        }

        return ScanResult.rejected();
    }

    /**
     * Finds the lowest solid ceiling directly above referenceY within search limit, or -1 if open sky.
     */
    public static int findOverheadCeilingY(LevelReader world, int x, int z, int referenceY, int maxCheckDistance, PathPreset preset) {
        return findOverheadCeilingY(world, x, z, referenceY, maxCheckDistance, preset, true);
    }

    public static int findOverheadCeilingY(
            LevelReader world,
            int x,
            int z,
            int referenceY,
            int maxCheckDistance,
            PathPreset preset,
            boolean allowPaletteBlockMatch
    ) {
        int maxCheckY = Math.min(world.getMaxY() - 1, referenceY + maxCheckDistance);
        boolean sawClearance = false;

        for (int y = referenceY + 1; y <= maxCheckY; y++) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = world.getBlockState(pos);

            if (isDescendable(state)) {
                sawClearance = true;
            } else if (sawClearance) {
                if (isMatchPreset(state, preset, allowPaletteBlockMatch)) {
                    BlockState above = world.getBlockState(pos.above());
                    if (isDescendable(above) && (y - referenceY) <= 3) {
                        return -1;
                    }
                }
                return y;
            }
        }
        return -1;
    }

    /**
     * Determines whether a block state matches the path preset's replaceable ground criteria.
     */
    public static boolean isMatchPreset(BlockState state, PathPreset preset) {
        return isMatchPreset(state, preset, true);
    }

    /**
     * Determines whether a block state matches the path preset's replaceable ground criteria.
     * When {@code allowPaletteBlockMatch} is {@code false}, blocks only match through {@code replaceableTag}
     * (never via {@link PathPreset#containsBlock(BlockState)}).
     */
    public static boolean isMatchPreset(BlockState state, PathPreset preset, boolean allowPaletteBlockMatch) {
        if (state == null || state.isAir()) {
            return false;
        }
        if (preset == null) {
            return isNaturalGround(state);
        }
        if (allowPaletteBlockMatch && preset.containsBlock(state)) {
            return !isOre(state) && !isProtectedStructure(state);
        }

        String tagOrBlock = preset.replaceableTag();
        if (tagOrBlock == null || tagOrBlock.isBlank()) {
            return isNaturalGround(state);
        }

        if (tagOrBlock.startsWith("#")) {
            Identifier tagId = Identifier.tryParse(tagOrBlock.substring(1));
            if (tagId != null) {
                TagKey<Block> tagKey = TagKey.create(Registries.BLOCK, tagId);
                try {
                    var namedTag = BuiltInRegistries.BLOCK.get(tagKey);
                    if (namedTag.isPresent() && namedTag.get().size() > 0) {
                        return state.is(tagKey) && !isOre(state) && !isProtectedStructure(state);
                    }
                } catch (Exception ignored) {
                    // Fallback for unbound dynamic tags in unit tests
                }
                return isFallbackTagMatch(state, tagId);
            }
            return false;
        } else {
            Identifier blockId = Identifier.tryParse(tagOrBlock);
            if (blockId != null && BuiltInRegistries.BLOCK.containsKey(blockId)) {
                return state.is(BuiltInRegistries.BLOCK.getValue(blockId))
                        && !isOre(state) && !isProtectedStructure(state);
            }
            return false;
        }
    }

    public static boolean isNaturalGround(BlockState state) {
        if (state == null || state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }
        if (isOre(state) || isProtectedStructure(state)) {
            return false;
        }
        return isSoil(state) || isStone(state) || isSand(state) || isGravel(state)
                || isTerracottaOrSandstone(state) || isIceOrSnow(state)
                || isNetherOrEnd(state) || isDeepDarkOrLush(state);
    }

    public static boolean isOre(BlockState state) {
        return state.is(BlockTags.GOLD_ORES) || state.is(BlockTags.IRON_ORES) || state.is(BlockTags.COPPER_ORES)
                || state.is(Blocks.COAL_ORE) || state.is(Blocks.DEEPSLATE_COAL_ORE)
                || state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE)
                || state.is(Blocks.REDSTONE_ORE) || state.is(Blocks.DEEPSLATE_REDSTONE_ORE)
                || state.is(Blocks.LAPIS_ORE) || state.is(Blocks.DEEPSLATE_LAPIS_ORE)
                || state.is(Blocks.EMERALD_ORE) || state.is(Blocks.DEEPSLATE_EMERALD_ORE)
                || state.is(Blocks.ANCIENT_DEBRIS) || state.is(Blocks.NETHER_QUARTZ_ORE);
    }

    public static boolean isProtectedStructure(BlockState state) {
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)
                || state.is(BlockTags.BEDS) || state.is(BlockTags.SHULKER_BOXES)
                || state.is(BlockTags.WOOL) || state.is(BlockTags.IMPERMEABLE)
                || state.is(Blocks.GLASS) || state.is(Blocks.TINTED_GLASS)
                || state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST)
                || state.is(Blocks.BARREL) || state.is(Blocks.FURNACE)
                || state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER)
                || state.is(Blocks.HOPPER) || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.ANVIL) || state.is(Blocks.CHIPPED_ANVIL)
                || state.is(Blocks.DAMAGED_ANVIL) || state.is(Blocks.ENCHANTING_TABLE)
                || state.is(Blocks.BREWING_STAND) || state.is(Blocks.BEACON)
                || state.is(Blocks.BEDROCK) || state.is(Blocks.BARRIER)
                || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)
                || state.is(Blocks.SPAWNER) || state.is(Blocks.FARMLAND)) {
            return true;
        }
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return path.endsWith("_planks") || path.endsWith("_door") || path.endsWith("_trapdoor")
                || path.endsWith("_bed") || path.endsWith("_shulker_box")
                || path.endsWith("_wool") || path.endsWith("_stained_glass")
                || path.endsWith("_fence") || path.endsWith("_fence_gate");
    }

    public static boolean isTerracottaOrSandstone(BlockState state) {
        return state.is(BlockTags.TERRACOTTA) || state.is(Blocks.TERRACOTTA)
                || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE)
                || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK);
    }

    public static boolean isIceOrSnow(BlockState state) {
        return state.is(BlockTags.ICE) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
    }

    public static boolean isNetherOrEnd(BlockState state) {
        return state.is(BlockTags.BASE_STONE_NETHER) || state.is(Blocks.NETHERRACK)
                || state.is(Blocks.CRIMSON_NYLIUM) || state.is(Blocks.WARPED_NYLIUM)
                || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)
                || state.is(Blocks.BASALT) || state.is(Blocks.SMOOTH_BASALT)
                || state.is(Blocks.BLACKSTONE) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.END_STONE);
    }

    public static boolean isDeepDarkOrLush(BlockState state) {
        return state.is(BlockTags.SCULK_REPLACEABLE) || state.is(Blocks.SCULK)
                || state.is(Blocks.SCULK_CATALYST) || state.is(Blocks.CLAY) || state.is(Blocks.MOSS_BLOCK);
    }

    private static boolean isFallbackTagMatch(BlockState state, Identifier tagId) {
        if (isOre(state) || isProtectedStructure(state)) {
            return false;
        }
        return switch (tagId.getPath()) {
            case "sands" -> isSand(state);
            case "gravels" -> isGravel(state);
            case "stones" -> isStone(state);
            case "soils", "whitelisted_soils" -> isSoil(state);
            case "natural_terrains" -> isNaturalGround(state);
            default -> false;
        };
    }

    public static boolean isSoil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.PODZOL) || state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MUDDY_MANGROVE_ROOTS) || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.MYCELIUM);
    }

    public static boolean isSand(BlockState state) {
        return state.is(BlockTags.SAND) || state.is(Blocks.SAND)
                || state.is(Blocks.RED_SAND) || state.is(Blocks.SUSPICIOUS_SAND);
    }

    public static boolean isGravel(BlockState state) {
        return state.is(Blocks.GRAVEL) || state.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    public static boolean isStone(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.STONE)
                || state.is(Blocks.DEEPSLATE)
                || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE)
                || state.is(Blocks.GRANITE) || state.is(Blocks.TUFF);
    }

    /**
     * Determines whether a block state can be penetrated during downward scanning (air, foliage, leaves, snow).
     */
    public static boolean isDescendable(BlockState state) {
        if (state == null || state.isAir()) {
            return true;
        }
        if (!state.getFluidState().isEmpty()) {
            return false;
        }
        if (state.getBlock() instanceof LeavesBlock
                || state.getBlock() instanceof DoublePlantBlock) {
            return true;
        }
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.FLOWERS)
                || state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.SCULK_VEIN) || state.is(Blocks.HANGING_ROOTS)
                || state.is(Blocks.GLOW_LICHEN) || state.is(Blocks.VINE)) {
            return true;
        }
        return state.canBeReplaced();
    }
}
