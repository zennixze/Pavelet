package com.pavelet.client.hud;

import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathGenerator;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.economy.DurabilityManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolDurabilityValidator;
import com.pavelet.economy.ToolRequirementResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Estimates material requirements and inventory sufficiency for Waypoint Mode routes.
 */
public final class MaterialCostEstimator {

    private MaterialCostEstimator() {
        // Utility class
    }

    /**
     * Immutable cost summary container for live HUD and GUI breakdown display.
     */
    public record CostSummary(
            int totalBlocks,
            Map<Item, Integer> required,
            Map<Item, Integer> missing,
            Map<String, com.pavelet.economy.ToolRequirementResolver.ToolDurabilitySummary> toolCosts,
            boolean isSufficient,
            double sufficientRatio
    ) {
        public static final CostSummary EMPTY = new CostSummary(0, Map.of(), Map.of(), Map.of(), true, 1.0);

        public CostSummary(int totalBlocks, Map<Item, Integer> required, Map<Item, Integer> missing, boolean isSufficient) {
            this(totalBlocks, required, missing, Map.of(), isSufficient, calculateRatio(required, missing, Map.of()));
        }

        public CostSummary(int totalBlocks, Map<Item, Integer> required, Map<Item, Integer> missing,
                           Map<String, com.pavelet.economy.ToolRequirementResolver.ToolDurabilitySummary> toolCosts, boolean isSufficient) {
            this(totalBlocks, required, missing, toolCosts, isSufficient, calculateRatio(required, missing, toolCosts));
        }

        private static double calculateRatio(
                Map<Item, Integer> required,
                Map<Item, Integer> missing,
                Map<String, com.pavelet.economy.ToolRequirementResolver.ToolDurabilitySummary> toolCosts
        ) {
            double itemRatio = 1.0;
            if (required != null && !required.isEmpty()) {
                int totalRequired = required.values().stream().mapToInt(Integer::intValue).sum();
                int totalMissing = (missing != null) ? missing.values().stream().mapToInt(Integer::intValue).sum() : 0;
                if (totalRequired > 0) {
                    itemRatio = Math.clamp(1.0 - ((double) totalMissing / totalRequired), 0.0, 1.0);
                }
            } else if (missing != null && !missing.isEmpty()) {
                itemRatio = 0.0;
            }

            double toolRatio = 1.0;
            if (toolCosts != null && !toolCosts.isEmpty()) {
                for (var summary : toolCosts.values()) {
                    if (summary.durabilityNeeded() > 0) {
                        double r = Math.clamp((double) summary.durabilityAvailable() / summary.durabilityNeeded(), 0.0, 1.0);
                        toolRatio = Math.min(toolRatio, r);
                    }
                }
            }

            return Math.min(itemRatio, toolRatio);
        }
    }

    /**
     * Estimates material costs for an active waypoint spline route using effective server/local rules.
     */
    public static CostSummary estimateWaypointCost(
            Level level,
            Container container,
            List<BlockPos> waypoints,
            int radius,
            PathPreset preset,
            boolean isCreative
    ) {
        PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
        Identifier boundToolId = ClientInteractionHandler.getPlayerData(null).boundTool();
        return estimateWaypointCost(
                level, container, waypoints, radius, preset, isCreative,
                effectiveConfig.requireMaterialsInSurvival,
                effectiveConfig.consumeToolDurability,
                effectiveConfig.requireCorrectToolType,
                effectiveConfig.protectCoreZone,
                boundToolId
        );
    }

    /**
     * Explicit-rules overload for deterministic estimation and testing with full client/server parity.
     */
    public static CostSummary estimateWaypointCost(
            Level level,
            Container container,
            List<BlockPos> waypoints,
            int radius,
            PathPreset preset,
            boolean isCreative,
            boolean requireMaterialsInSurvival,
            boolean consumeToolDurability,
            boolean requireCorrectToolType,
            boolean protectCoreZone,
            Identifier boundToolId
    ) {
        if (level == null || waypoints == null || waypoints.size() < 2 || preset == null) {
            return CostSummary.EMPTY;
        }

        if (isCreative || container == null) {
            return new CostSummary(waypoints.size() * radius * 8, Map.of(), Map.of(), Map.of(), true);
        }

        ClientWaypointSession session = ClientWaypointSession.getInstance();
        boolean allowPaletteBlockMatch = PaveletServerState.shouldAllowPaletteBlockMatch(preset);
        Map<BlockPos, BlockState> plannedStates;
        if (session.getWaypoints().equals(waypoints)
                && protectCoreZone == PaveletServerState.getEffectiveConfig().protectCoreZone) {
            // While a Visual Blueprint stencil is locked, avoid clobbering its frozen planned snapshot
            // if a GUI preview (e.g. Materials tab) inspects a different draft preset or radius.
            Map<BlockPos, BlockState> existingCached = session.getCachedPlannedStatesIfMatching(
                    preset, radius, protectCoreZone, allowPaletteBlockMatch);
            if (existingCached != null) {
                plannedStates = existingCached;
            } else if (PaveletServerState.isStencilLocked()) {
                plannedStates = PathGenerator.computePlannedBlockStates(
                        level, waypoints, preset, radius, protectCoreZone, allowPaletteBlockMatch);
            } else {
                plannedStates = session.getOrComputePlannedStates(level, preset, radius);
            }
        } else {
            plannedStates = PathGenerator.computePlannedBlockStates(
                    level, waypoints, preset, radius, protectCoreZone, allowPaletteBlockMatch);
        }

        Map<Item, Integer> required = new LinkedHashMap<>();
        int totalMutations = 0;

        for (Map.Entry<BlockPos, BlockState> entry : plannedStates.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState targetState = entry.getValue();
            BlockState currentState = level.getBlockState(pos);

            if (DurabilityManager.shouldMutate(currentState, targetState)) {
                if (requireMaterialsInSurvival) {
                    Item item = InventoryValidator.getRequiredItem(currentState, targetState);
                    if (item != null && item != Blocks.AIR.asItem() && item != Items.AIR) {
                        required.merge(item, 1, Integer::sum);
                    }
                }
                totalMutations++;
            }
        }

        Map<Item, Integer> missing = requireMaterialsInSurvival ? calculateMissing(container, required) : Map.of();

        List<BlockPos> plannedPositions = new ArrayList<>(plannedStates.keySet());
        InventoryValidator.ToolDurabilityValidation toolValidation = ToolDurabilityValidator.validateToolDurability(
                level, container, plannedPositions, plannedStates, false,
                consumeToolDurability, requireCorrectToolType, boundToolId
        );
        Map<String, ToolRequirementResolver.ToolDurabilitySummary> toolCosts = toolValidation.summaries();
        boolean toolsSufficient = toolValidation.passed();

        boolean overallSufficient = missing.isEmpty() && toolsSufficient;
        return new CostSummary(totalMutations, Collections.unmodifiableMap(required),
                Collections.unmodifiableMap(missing),
                Collections.unmodifiableMap(toolCosts), overallSufficient);
    }

    private static Map<Item, Integer> calculateMissing(Container container, Map<Item, Integer> required) {
        Map<Item, Integer> missing = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> entry : required.entrySet()) {
            Item item = entry.getKey();
            int needed = entry.getValue();
            int available = countItem(container, item);
            if (available < needed) {
                missing.put(item, needed - available);
            }
        }
        return missing;
    }

    /**
     * Counts the total items in container, delegating to InventoryValidator for deep Shulker Box scanning.
     */
    public static int countItem(Container container, Item item) {
        return com.pavelet.economy.InventoryValidator.countItem(container, item);
    }

    /**
     * Formats an item count into stack notation, e.g. 156 -> "156 (2s 28)" or 45 -> "45".
     */
    public static String formatStackNotation(int count) {
        if (count < 64) {
            return String.valueOf(count);
        }
        int stacks = count / 64;
        int rem = count % 64;
        if (rem == 0) {
            return String.format("%d (%ds)", count, stacks);
        }
        return String.format("%d (%ds %d)", count, stacks, rem);
    }

    /**
     * Formats an item count into compact stack notation, e.g. 156 -> "2s 28" or 45 -> "45".
     */
    public static String formatShortStack(int count) {
        if (count < 64) {
            return String.valueOf(count);
        }
        int stacks = count / 64;
        int rem = count % 64;
        if (rem == 0) {
            return String.format("%ds", stacks);
        }
        return String.format("%ds %d", stacks, rem);
    }
}
