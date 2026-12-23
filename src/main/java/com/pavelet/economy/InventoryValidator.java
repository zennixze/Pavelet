package com.pavelet.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates player inventory material availability and handles transactional batch deductions
 * against survival constraints.
 */
public final class InventoryValidator {

    private InventoryValidator() {
        // Utility class
    }

    /**
     * Requirement breakdown for a specific item in a planned batch operation.
     */
    public record MaterialRequirement(Item item, int requiredCount, int availableCount) {

        public int missingCount() {
            return Math.max(0, requiredCount - availableCount);
        }

        public boolean isSufficient() {
            return availableCount >= requiredCount;
        }
    }

    /**
     * Result of batch validation for waypoint path generation.
     */
    public record ValidationResult(boolean passed, Map<Item, MaterialRequirement> requirements, int totalBlocks) {

        public int totalMissingItems() {
            return requirements.values().stream().mapToInt(MaterialRequirement::missingCount).sum();
        }
    }

    /** Result of tool durability pre-validation. */
    public record ToolDurabilityValidation(
            boolean passed,
            Map<String, ToolRequirementResolver.ToolDurabilitySummary> summaries
    ) {
        public static final ToolDurabilityValidation PASSED =
                new ToolDurabilityValidation(true, Map.of());
    }

    public static ToolDurabilityValidation validateToolDurability(
            LevelAccessor level, Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative
    ) {
        return ToolDurabilityValidator.validateToolDurability(level, container, plannedPositions, targetStates, isCreative, null);
    }

    public static ToolDurabilityValidation validateToolDurability(
            LevelAccessor level, Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative,
            Identifier boundToolId
    ) {
        return ToolDurabilityValidator.validateToolDurability(level, container, plannedPositions, targetStates, isCreative, boundToolId);
    }

    /**
     * Checks whether a target block state is legally placeable in Survival mode.
     * Excludes fluids, operator/creative-only technical blocks, and blocks without an associated item
     * (except Blocks.DIRT_PATH which maps to shovel conversion or Items.DIRT).
     */
    public static boolean isSurvivalPlaceableTarget(BlockState targetState) {
        if (targetState == null || targetState.isAir()) {
            return false;
        }
        if (!targetState.getFluidState().isEmpty()) {
            return false;
        }
        if (targetState.is(Blocks.DIRT_PATH)) {
            return true;
        }
        if (targetState.is(Blocks.LIGHT) || targetState.is(Blocks.BARRIER) || targetState.is(Blocks.BEDROCK)
                || targetState.is(Blocks.COMMAND_BLOCK) || targetState.is(Blocks.CHAIN_COMMAND_BLOCK)
                || targetState.is(Blocks.REPEATING_COMMAND_BLOCK) || targetState.is(Blocks.STRUCTURE_BLOCK)
                || targetState.is(Blocks.STRUCTURE_VOID) || targetState.is(Blocks.JIGSAW)
                || targetState.is(Blocks.SPAWNER) || targetState.is(Blocks.TRIAL_SPAWNER)
                || targetState.is(Blocks.VAULT) || targetState.is(Blocks.END_PORTAL_FRAME)
                || targetState.is(Blocks.REINFORCED_DEEPSLATE) || targetState.is(Blocks.PETRIFIED_OAK_SLAB)) {
            return false;
        }
        Item item = targetState.getBlock().asItem();
        return item != null && item != Items.AIR;
    }

    /**
     * Collects identifiers of any planned target blocks that cannot be legitimately placed in Survival mode.
     */
    public static List<Identifier> findDisallowedSurvivalBlocks(
            LevelAccessor level,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates
    ) {
        if (plannedPositions == null || plannedPositions.isEmpty() || targetStates == null) {
            return List.of();
        }
        Set<Identifier> disallowed = new LinkedHashSet<>();
        for (BlockPos pos : plannedPositions) {
            BlockState targetState = targetStates.get(pos);
            if (targetState == null || targetState.isAir()) {
                continue;
            }
            BlockState currentState = level != null ? level.getBlockState(pos) : null;
            if (!DurabilityManager.shouldMutate(currentState, targetState)) {
                continue;
            }
            if (!isSurvivalPlaceableTarget(targetState)) {
                disallowed.add(BuiltInRegistries.BLOCK.getKey(targetState.getBlock()));
            }
        }
        return List.copyOf(disallowed);
    }

    /**
     * Pre-validates material availability against actual world terrain and zero-waste idempotency.
     */
    public static ValidationResult validateBatch(
            LevelAccessor level,
            Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative
    ) {
        return validateBatch(level, container, plannedPositions, targetStates, isCreative, Map.of());
    }

    /**
     * Pre-validates material availability against actual world terrain, zero-waste idempotency,
     * Survival non-item block safety, and optional escrow credits from an active task being overridden.
     */
    public static ValidationResult validateBatch(
            LevelAccessor level,
            Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative,
            Map<Item, Integer> escrowCredits
    ) {
        int total = plannedPositions != null ? plannedPositions.size() : 0;
        if (isCreative) {
            return new ValidationResult(true, Collections.emptyMap(), total);
        }
        if (plannedPositions == null || plannedPositions.isEmpty() || targetStates == null) {
            return new ValidationResult(true, Collections.emptyMap(), 0);
        }

        boolean hasDisallowedBlock = false;
        Map<Item, Integer> requiredCounts = new LinkedHashMap<>();
        for (BlockPos pos : plannedPositions) {
            BlockState targetState = targetStates.get(pos);
            if (targetState == null || targetState.isAir()) {
                continue;
            }
            BlockState currentState = level != null ? level.getBlockState(pos) : null;
            if (DurabilityManager.shouldMutate(currentState, targetState) && !isSurvivalPlaceableTarget(targetState)) {
                hasDisallowedBlock = true;
                continue;
            }
            Item requiredItem = getRequiredItem(currentState, targetState);
            if (requiredItem != null && requiredItem != Items.AIR) {
                requiredCounts.put(requiredItem, requiredCounts.getOrDefault(requiredItem, 0) + 1);
            }
        }

        if (requiredCounts.isEmpty()) {
            return new ValidationResult(!hasDisallowedBlock, Collections.emptyMap(), total);
        }

        boolean allSufficient = !hasDisallowedBlock;
        Map<Item, MaterialRequirement> requirementMap = new LinkedHashMap<>();

        for (Map.Entry<Item, Integer> entry : requiredCounts.entrySet()) {
            Item item = entry.getKey();
            int required = entry.getValue();
            int credit = (escrowCredits != null) ? Math.max(0, escrowCredits.getOrDefault(item, 0)) : 0;
            int available = countItem(container, item) + credit;

            MaterialRequirement req = new MaterialRequirement(item, required, available);
            requirementMap.put(item, req);
            if (!req.isSufficient()) {
                allSufficient = false;
            }
        }

        return new ValidationResult(allSufficient, Collections.unmodifiableMap(requirementMap), total);
    }

    public static ValidationResult validateBatch(Player player, List<BlockState> plannedPlacements, boolean isCreative) {
        if (isCreative || (player != null && (player.isCreative() || player.getAbilities().instabuild))) {
            int total = plannedPlacements != null ? plannedPlacements.size() : 0;
            return new ValidationResult(true, Collections.emptyMap(), total);
        }
        return validateBatch(player != null ? player.getInventory() : null, plannedPlacements, isCreative);
    }

    public static ValidationResult validateBatch(Container container, List<BlockState> plannedPlacements, boolean isCreative) {
        int total = plannedPlacements != null ? plannedPlacements.size() : 0;
        if (isCreative) {
            return new ValidationResult(true, Collections.emptyMap(), total);
        }
        if (plannedPlacements == null || plannedPlacements.isEmpty()) {
            return new ValidationResult(true, Collections.emptyMap(), 0);
        }

        Map<Item, Integer> requiredCounts = new LinkedHashMap<>();
        for (BlockState state : plannedPlacements) {
            if (state == null || state.isAir()) {
                continue;
            }
            Item item = state.getBlock().asItem();
            if (item == null || item == Items.AIR) {
                continue;
            }
            requiredCounts.put(item, requiredCounts.getOrDefault(item, 0) + 1);
        }

        if (requiredCounts.isEmpty()) {
            return new ValidationResult(true, Collections.emptyMap(), total);
        }

        boolean allSufficient = true;
        Map<Item, MaterialRequirement> requirementMap = new LinkedHashMap<>();

        for (Map.Entry<Item, Integer> entry : requiredCounts.entrySet()) {
            Item item = entry.getKey();
            int required = entry.getValue();
            int available = countItem(container, item);

            MaterialRequirement req = new MaterialRequirement(item, required, available);
            requirementMap.put(item, req);
            if (!req.isSufficient()) {
                allSufficient = false;
            }
        }

        return new ValidationResult(allSufficient, Collections.unmodifiableMap(requirementMap), total);
    }

    public static int countItem(Player player, Item item) {
        return ContainerDeepScanner.countItem(player, item);
    }

    public static int countItem(Container container, Item item) {
        return ContainerDeepScanner.countItem(container, item);
    }

    public static boolean deductMaterial(Player player, Item item, int count) {
        return ContainerDeepScanner.deductMaterial(player, item, count);
    }

    public static boolean deductMaterial(Container container, Item item, int count) {
        return ContainerDeepScanner.deductMaterial(container, item, count);
    }

    public static boolean deductBatch(Player player, Map<Item, Integer> items) {
        return ContainerDeepScanner.deductBatch(player, items);
    }

    public static boolean deductBatch(Container container, Map<Item, Integer> items) {
        return ContainerDeepScanner.deductBatch(container, items);
    }

    public static boolean isConvertibleToDirtPath(BlockState state) {
        if (state == null) {
            return false;
        }
        return state.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                || state.is(net.minecraft.world.level.block.Blocks.DIRT)
                || state.is(net.minecraft.world.level.block.Blocks.COARSE_DIRT)
                || state.is(net.minecraft.world.level.block.Blocks.ROOTED_DIRT)
                || state.is(net.minecraft.world.level.block.Blocks.PODZOL)
                || state.is(net.minecraft.world.level.block.Blocks.MYCELIUM);
    }

    public static Item getRequiredItem(BlockState currentState, BlockState targetState) {
        if (targetState == null || targetState.isAir()) {
            return Items.AIR;
        }
        if (currentState != null && currentState.equals(targetState)) {
            return Items.AIR; // Idempotent match: 0 items required
        }
        if (targetState.is(net.minecraft.world.level.block.Blocks.DIRT_PATH)) {
            if (currentState != null && isConvertibleToDirtPath(currentState)) {
                return Items.AIR;
            }
            return Items.DIRT;
        }
        Item item = targetState.getBlock().asItem();
        return item != null ? item : Items.AIR;
    }
}
