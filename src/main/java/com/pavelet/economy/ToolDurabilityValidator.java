package com.pavelet.economy;

import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Validates tool durability requirements and pooling for planned block mutations.
 */
public final class ToolDurabilityValidator {

    private ToolDurabilityValidator() {}

    /**
     * Pre-validates that the player has sufficient tool durability pooled across matching tools.
     */
    public static InventoryValidator.ToolDurabilityValidation validateToolDurability(
            LevelAccessor level, Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative
    ) {
        return validateToolDurability(level, container, plannedPositions, targetStates, isCreative, null);
    }

    /**
     * Pre-validates tool durability using either per-block tool tags (when requireCorrectToolType is true)
     * or the pooled durability of any mining/bound tool in inventory (when requireCorrectToolType is false).
     */
    public static InventoryValidator.ToolDurabilityValidation validateToolDurability(
            LevelAccessor level, Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative,
            Identifier boundToolId
    ) {
        PaveletConfig config = PaveletConfig.getInstance();
        return validateToolDurability(
                level, container, plannedPositions, targetStates, isCreative,
                config.consumeToolDurability, config.requireCorrectToolType, boundToolId
        );
    }

    /**
     * Explicit-rules overload for client/server rule parity (e.g. synced remote server config).
     */
    public static InventoryValidator.ToolDurabilityValidation validateToolDurability(
            LevelAccessor level, Container container,
            List<BlockPos> plannedPositions,
            Map<BlockPos, BlockState> targetStates,
            boolean isCreative,
            boolean consumeToolDurability,
            boolean requireCorrectToolType,
            Identifier boundToolId
    ) {
        if (isCreative || !consumeToolDurability) {
            return InventoryValidator.ToolDurabilityValidation.PASSED;
        }
        if (plannedPositions == null || plannedPositions.isEmpty() || targetStates == null) {
            return InventoryValidator.ToolDurabilityValidation.PASSED;
        }

        if (!requireCorrectToolType) {
            Identifier effectiveBoundTool = boundToolId != null ? boundToolId : PlayerPaveletData.getDefaultBoundTool();
            if (!ToolRequirementResolver.isBoundToolDamageable(container, effectiveBoundTool)) {
                return InventoryValidator.ToolDurabilityValidation.PASSED;
            }
            int mutations = 0;
            for (BlockPos pos : plannedPositions) {
                BlockState target = targetStates.get(pos);
                if (target == null || target.isAir()) continue;
                BlockState current = level != null ? level.getBlockState(pos) : null;
                if (DurabilityManager.shouldMutate(current, target)) {
                    mutations++;
                }
            }
            if (mutations == 0) {
                return InventoryValidator.ToolDurabilityValidation.PASSED;
            }
            int available = container != null
                    ? ToolRequirementResolver.countAnyMiningToolDurability(container, effectiveBoundTool) : 0;
            int toolCount = container != null
                    ? ToolRequirementResolver.countAnyMiningTools(container, effectiveBoundTool) : 0;
            String label = ToolRequirementResolver.GENERIC_TOOL_TYPE;
            var summary = new ToolRequirementResolver.ToolDurabilitySummary(label, mutations, available, toolCount);
            return new InventoryValidator.ToolDurabilityValidation(summary.isSufficient(), Map.of(label, summary));
        }

        Map<TagKey<Item>, Integer> durabilityNeeded = new LinkedHashMap<>();
        for (BlockPos pos : plannedPositions) {
            BlockState target = targetStates.get(pos);
            if (target == null || target.isAir()) continue;
            BlockState current = level != null ? level.getBlockState(pos) : null;
            if (DurabilityManager.shouldMutate(current, target)) {
                TagKey<Item> toolTag = ToolRequirementResolver.getRequiredToolTag(current, target);
                if (toolTag != null) {
                    durabilityNeeded.merge(toolTag, 1, Integer::sum);
                }
            }
        }

        if (durabilityNeeded.isEmpty()) return InventoryValidator.ToolDurabilityValidation.PASSED;

        boolean allSufficient = true;
        Map<String, ToolRequirementResolver.ToolDurabilitySummary> summaries = new LinkedHashMap<>();
        for (var entry : durabilityNeeded.entrySet()) {
            var tag = entry.getKey();
            int needed = entry.getValue();
            int available = container != null
                    ? ToolRequirementResolver.countTotalDurability(container, tag) : 0;
            int toolCount = container != null
                    ? ToolRequirementResolver.countTools(container, tag) : 0;
            String toolType = tag.location().getPath();
            var summary = new ToolRequirementResolver.ToolDurabilitySummary(
                    toolType, needed, available, toolCount);
            summaries.put(toolType, summary);
            if (!summary.isSufficient()) allSufficient = false;
        }

        return new InventoryValidator.ToolDurabilityValidation(allSufficient, Collections.unmodifiableMap(summaries));
    }
}
