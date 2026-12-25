package com.pavelet.core.generator;

import com.pavelet.config.PaveletConfig;
import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.ColumnPos;
import com.pavelet.core.math.Point3d;
import com.pavelet.core.math.SimplexNoiseHelper;
import com.pavelet.core.math.SplineSampler;
import com.pavelet.core.scanner.GroundScanner;
import com.pavelet.core.scanner.ScanResult;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.server.interaction.ServerInteractionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * Service orchestrator for multi-node Catmull-Rom spline path generation
 * with organic edge meandering, edge dithering, and radial placement zoning.
 */
public final class PathGenerator {

    public static final double SPLINE_SAMPLE_STEP = 0.5;

    private PathGenerator() {}

    public static PathPlanResult planSplinePath(
            LevelAccessor world,
            Container container,
            UUID playerId,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            boolean isCreative
    ) {
        return planSplinePath(world, container, playerId, waypoints, preset, radius, isCreative, null, Map.of());
    }

    public static PathPlanResult planSplinePath(
            LevelAccessor world,
            Container container,
            UUID playerId,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            boolean isCreative,
            Identifier boundToolId,
            Map<Item, Integer> escrowCredits
    ) {
        return planSplinePath(world, container, playerId, waypoints, preset, radius, isCreative, boundToolId, escrowCredits, true);
    }

    public static PathPlanResult planSplinePath(
            LevelAccessor world,
            Container container,
            UUID playerId,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            boolean isCreative,
            Identifier boundToolId,
            Map<Item, Integer> escrowCredits,
            boolean allowPaletteBlockMatch
    ) {
        if (world == null || waypoints == null || waypoints.size() < 2 || preset == null || playerId == null) {
            return PathPlanResult.failure("Invalid path parameters or insufficient waypoints");
        }

        PaveletConfig config = PaveletConfig.getInstance();
        double totalLength = 0.0;
        for (int i = 1; i < waypoints.size(); i++) {
            double segDist = Math.sqrt(waypoints.get(i).distSqr(waypoints.get(i - 1)));
            if (segDist > config.maxSegmentLength) {
                return PathPlanResult.failure(String.format(
                        "Segment length (%.1f blocks) exceeds maximum allowed (%d blocks)",
                        segDist, config.maxSegmentLength));
            }
            totalLength += segDist;
            if (totalLength > config.maxTotalPathLength) {
                return PathPlanResult.failure(String.format(
                        "Total path length (%.1f blocks) exceeds maximum allowed (%d blocks)",
                        totalLength, config.maxTotalPathLength));
            }
        }

        int effectiveRadius = radius > 0
                ? Math.clamp(radius, PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS)
                : preset.defaultRadius();

        Map<ColumnPos, ColumnData> columnData = computeColumnData(waypoints, preset, effectiveRadius);
        List<BlockPos> plannedPositions = new ArrayList<>();
        Map<BlockPos, BlockState> targetStates = new LinkedHashMap<>();
        Map<BlockPos, List<BlockPos>> foliageMap = new LinkedHashMap<>();

        for (Map.Entry<ColumnPos, ColumnData> entry : columnData.entrySet()) {
            ColumnPos col = entry.getKey();
            ColumnData colData = entry.getValue();
            ColumnJitterResult jitter = evaluateColumnJitter(col, colData.distance(), effectiveRadius, preset);
            if (jitter.shouldSkip()) continue;

            ScanResult scan = GroundScanner.scanColumn(world, col.x(), col.z(), colData.referenceY(), preset, allowPaletteBlockMatch);
            if (!scan.isValid() || (scan.isSteepSlope() && !preset.terraformSteepSections())) continue;

            BlockPos groundPos = scan.targetGroundPos();
            BlockState targetState = sampleTargetBlockState(groundPos, preset, jitter.normalizedDistance());
            if (world != null && config.protectCoreZone) {
                BlockState currentWorldState = world.getBlockState(groundPos);
                Identifier currentBlockId = BuiltInRegistries.BLOCK.getKey(currentWorldState.getBlock());
                if (preset.shouldPreservePlacement(currentBlockId, jitter.normalizedDistance())) {
                    targetState = currentWorldState;
                }
            }
            plannedPositions.add(groundPos);
            targetStates.put(groundPos, targetState);
            if (preset.clearFoliage() && scan.foliagePositionsToClear() != null && !scan.foliagePositionsToClear().isEmpty()) {
                foliageMap.put(groundPos, scan.foliagePositionsToClear());
            }
        }

        boolean requireMaterials = !isCreative && config.requireMaterialsInSurvival;
        if (!isCreative) {
            List<Identifier> disallowed = InventoryValidator.findDisallowedSurvivalBlocks(world, plannedPositions, targetStates);
            if (!disallowed.isEmpty()) {
                String list = disallowed.stream().limit(3).map(Identifier::toString).collect(java.util.stream.Collectors.joining(", "));
                return PathPlanResult.failure("Preset contains blocks that cannot be placed in Survival mode: " + list);
            }
        }

        if (requireMaterials) {
            InventoryValidator.ValidationResult validation = InventoryValidator.validateBatch(
                    world, container, plannedPositions, targetStates, false, escrowCredits);
            if (!validation.passed()) return PathPlanResult.insufficientMaterials(validation);
        }

        if (!isCreative && config.consumeToolDurability) {
            InventoryValidator.ToolDurabilityValidation durabilityCheck =
                    InventoryValidator.validateToolDurability(world, container, plannedPositions, targetStates, false, boundToolId);
            if (!durabilityCheck.passed()) return PathPlanResult.insufficientDurability(durabilityCheck);
        }

        PathBuildTask.BuildMode mode = isCreative || !config.survivalProximityMode
                ? PathBuildTask.BuildMode.INSTANT : PathBuildTask.BuildMode.PROXIMITY;
        ResourceKey<Level> dimension = (world instanceof Level lvl) ? lvl.dimension() : null;
        return PathPlanResult.success(new PathBuildTask(
                playerId, plannedPositions, targetStates, foliageMap, isCreative, mode, dimension, preset, boundToolId, allowPaletteBlockMatch));
    }

    /**
     * Computes the deterministic target BlockStates for planned ground positions along the spline path.
     * Factors in Simplex noise palettes and all 4 placement zones (CORE, EDGE, BORDER, ANY).
     *
     * @param world     level accessor for terrain scanning
     * @param waypoints spline waypoint nodes (N >= 2)
     * @param preset    active path preset configuration
     * @param radius    effective path width radius
     * @return Map of planned ground BlockPos to target BlockState
     */
    public static Map<BlockPos, BlockState> computePlannedBlockStates(
            LevelAccessor world,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius
    ) {
        return computePlannedBlockStates(world, waypoints, preset, radius, PaveletConfig.getInstance().protectCoreZone);
    }

    public static Map<BlockPos, BlockState> computePlannedBlockStates(
            LevelAccessor world,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            boolean protectCoreZone
    ) {
        return computePlannedBlockStates(world, waypoints, preset, radius, protectCoreZone, true);
    }

    public static Map<BlockPos, BlockState> computePlannedBlockStates(
            LevelAccessor world,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            boolean protectCoreZone,
            boolean allowPaletteBlockMatch
    ) {
        if (world == null || waypoints == null || waypoints.size() < 2 || preset == null || radius < 1) {
            return Collections.emptyMap();
        }

        Map<ColumnPos, ColumnData> columnData = computeColumnData(waypoints, preset, radius);
        Map<BlockPos, BlockState> plannedStates = new LinkedHashMap<>();

        for (Map.Entry<ColumnPos, ColumnData> entry : columnData.entrySet()) {
            ColumnPos col = entry.getKey();
            ColumnData colData = entry.getValue();
            ColumnJitterResult jitter = evaluateColumnJitter(col, colData.distance(), radius, preset);
            if (jitter.shouldSkip()) continue;

            ScanResult scan = GroundScanner.scanColumn(world, col.x(), col.z(), colData.referenceY(), preset, allowPaletteBlockMatch);
            if (!scan.isValid() || (scan.isSteepSlope() && !preset.terraformSteepSections())) continue;

            BlockPos groundPos = scan.targetGroundPos();
            BlockState targetState = sampleTargetBlockState(groundPos, preset, jitter.normalizedDistance());
            if (world != null && protectCoreZone) {
                BlockState currentWorldState = world.getBlockState(groundPos);
                Identifier currentBlockId = BuiltInRegistries.BLOCK.getKey(currentWorldState.getBlock());
                if (preset.shouldPreservePlacement(currentBlockId, jitter.normalizedDistance())) {
                    targetState = currentWorldState;
                }
            }
            plannedStates.put(groundPos, targetState);
        }

        return plannedStates;
    }

    public record ColumnData(double distance, int referenceY) {}

    public static Map<ColumnPos, ColumnData> computeColumnData(List<BlockPos> waypoints, PathPreset preset, int radius) {
        List<Point3d> points = waypoints.stream()
                .map(p -> new Point3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5))
                .toList();

        CatmullRomSpline spline = new CatmullRomSpline(points);
        SplineSampler sampler = new SplineSampler(spline);
        List<Point3d> samplePoints = sampler.sampleEquidistant(SPLINE_SAMPLE_STEP);
        List<Point3d> meanderedSamples = applyLateralMeandering(samplePoints, preset.seed(), preset.noiseScale());

        double maxSearchRadius = computeMaxSearchRadius(radius, preset);
        Map<ColumnPos, ColumnData> columnData = new LinkedHashMap<>();
        for (Point3d sample : meanderedSamples) {
            Map<ColumnPos, Double> stamped = SplineSampler.stampDiscWithDistances(sample, maxSearchRadius);
            int sampleY = (int) Math.round(sample.y());
            for (Map.Entry<ColumnPos, Double> e : stamped.entrySet()) {
                ColumnPos col = e.getKey();
                double dist = e.getValue();
                columnData.merge(col, new ColumnData(dist, sampleY), (existing, fresh) ->
                        fresh.distance() < existing.distance() ? fresh : existing
                );
            }
        }
        return columnData;
    }

    public static List<Point3d> applyLateralMeandering(List<Point3d> samples, long seed, double noiseScale) {
        if (samples == null || samples.size() < 3) {
            return samples != null ? samples : List.of();
        }

        List<Point3d> result = new ArrayList<>(samples.size());
        int size = samples.size();

        for (int i = 0; i < size; i++) {
            Point3d current = samples.get(i);
            if (i == 0 || i == size - 1) {
                result.add(current);
                continue;
            }

            Point3d prev = samples.get(Math.max(0, i - 1));
            Point3d next = samples.get(Math.min(size - 1, i + 1));
            double dx = next.x() - prev.x();
            double dz = next.z() - prev.z();
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1e-4) {
                result.add(current);
                continue;
            }

            double nx = -dz / len;
            double nz = dx / len;
            double meanderNoise = SimplexNoiseHelper.sampleNoise(current.x(), current.z(), seed + 3333, noiseScale * 0.5) * 2.0 - 1.0;
            double lateralOffset = meanderNoise * 0.85;
            result.add(new Point3d(current.x() + nx * lateralOffset, current.y(), current.z() + nz * lateralOffset));
        }

        return result;
    }

    public static PathPlanResult planSplinePath(ServerLevel world, ServerPlayer player, List<BlockPos> waypoints, PathPreset preset, int radius) {
        return planSplinePath(world, player, waypoints, preset, radius, Map.of());
    }

    public static PathPlanResult planSplinePath(
            ServerLevel world,
            ServerPlayer player,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            Map<Item, Integer> escrowCredits
    ) {
        return planSplinePath(world, player, waypoints, preset, radius, escrowCredits, true);
    }

    public static PathPlanResult planSplinePath(
            ServerLevel world,
            ServerPlayer player,
            List<BlockPos> waypoints,
            PathPreset preset,
            int radius,
            Map<Item, Integer> escrowCredits,
            boolean allowPaletteBlockMatch
    ) {
        if (player == null) return PathPlanResult.failure("Player cannot be null");
        boolean isCreative = player.isCreative() || player.getAbilities().instabuild;
        PlayerPaveletData data = ServerInteractionHandler.getPlayerData(player);
        Identifier boundToolId = data != null ? data.boundTool() : PlayerPaveletData.getDefaultBoundTool();
        return planSplinePath(world, player.getInventory(), player.getUUID(), waypoints, preset, radius, isCreative, boundToolId, escrowCredits, allowPaletteBlockMatch);
    }

    public record ColumnJitterResult(double normalizedDistance, boolean shouldSkip) {
        public static final ColumnJitterResult SKIP = new ColumnJitterResult(0.0, true);
    }

    public static double computeMaxSearchRadius(int radius, PathPreset preset) {
        return radius * (1.0 + preset.edgeJitter() * 0.85) + 1.5;
    }

    public static ColumnJitterResult evaluateColumnJitter(ColumnPos col, double distance, int radius, PathPreset preset) {
        double jitterNoise = SimplexNoiseHelper.sampleNoise(col.x(), col.z(), preset.seed() + 7919, preset.noiseScale() * 0.8) * 2.0 - 1.0;
        double effectiveRadius = Math.max(0.75, radius * (1.0 + preset.edgeJitter() * jitterNoise * 0.85));
        if (distance > effectiveRadius) return ColumnJitterResult.SKIP;

        double normalizedDist = Math.clamp(distance / effectiveRadius, 0.0, 1.0);
        if (normalizedDist > 0.75 && preset.edgeJitter() > 0.1) {
            double fadeChance = (normalizedDist - 0.75) / 0.25;
            double ditherNoise = SimplexNoiseHelper.sampleUniformNoise(col.x(), col.z(), preset.seed() + 9999, 0.45);
            if (ditherNoise < fadeChance * 0.70) return ColumnJitterResult.SKIP;
        }

        return new ColumnJitterResult(normalizedDist, false);
    }

    public static BlockState sampleTargetBlockState(BlockPos pos, PathPreset preset, double normalizedDist) {
        double noise = SimplexNoiseHelper.sampleUniformNoise(pos.getX(), pos.getZ(), preset.seed(), preset.noiseScale());
        Identifier blockId = preset.selectBlock(noise, normalizedDist);
        if (blockId != null && BuiltInRegistries.BLOCK.containsKey(blockId)) {
            return BuiltInRegistries.BLOCK.getValue(blockId).defaultBlockState();
        }
        return Blocks.DIRT.defaultBlockState();
    }
}
