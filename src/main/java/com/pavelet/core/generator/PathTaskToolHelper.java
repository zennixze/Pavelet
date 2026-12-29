package com.pavelet.core.generator;

import com.pavelet.economy.DurabilityManager;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.util.PaveletMessages;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Manages tool validation, automatic hotbar tool swapping, and durability consumption during path execution.
 */
public final class PathTaskToolHelper {

    private PathTaskToolHelper() {
        // Utility class
    }

    /**
     * Ensures the player holds a tool matching the required block tool tag, swapping from inventory if needed.
     * Returns null if a tool is required but none with remaining durability exists.
     */
    public static ItemStack ensureMatchingTool(
            ServerPlayer serverPlayer,
            ItemStack currentTool,
            BlockState currentState,
            BlockState targetState
    ) {
        if (serverPlayer == null) {
            return currentTool;
        }
        TagKey<Item> requiredTag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
        if (requiredTag == null) {
            return ItemStack.EMPTY;
        }

        ItemStack tool = serverPlayer.getMainHandItem();
        if (tool.isEmpty() || !ToolRequirementResolver.isMatchingTool(tool, requiredTag)
                || !ToolRequirementResolver.hasRemainingDurability(tool)) {
            int slot = ToolRequirementResolver.findMatchingTool(serverPlayer.getInventory(), requiredTag);
            if (slot == -1) {
                String toolType = requiredTag.location().getPath();
                serverPlayer.sendSystemMessage(
                        PaveletMessages.error("pavelet.hud.no_tool_remaining",
                                "No %s remaining! Construction stopped.", toolType),
                        true);
                return null;
            }
            ItemStack replacement = serverPlayer.getInventory().getItem(slot);
            serverPlayer.getInventory().setItem(slot, serverPlayer.getMainHandItem());
            serverPlayer.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            tool = replacement;
            serverPlayer.sendSystemMessage(
                    PaveletMessages.warn("pavelet.hud.tool_equipped",
                            "Equipped %s (%s dur remaining)",
                            tool.getHoverName().getString(), formatDurability(tool)),
                    true);
        }
        return tool;
    }

    /**
     * Ensures the player holds their bound tool when requireCorrectToolType is false.
     * Returns ItemStack.EMPTY if the bound tool is non-damageable (0 wear), or null if no durable bound tool remains.
     */
    public static ItemStack ensureMatchingBoundTool(
            ServerPlayer serverPlayer,
            ItemStack currentTool,
            Identifier boundToolId
    ) {
        if (boundToolId == null) {
            return ItemStack.EMPTY;
        }
        if (!ToolRequirementResolver.isBoundToolDamageable(serverPlayer != null ? serverPlayer.getInventory() : null, boundToolId)) {
            return ItemStack.EMPTY;
        }
        if (serverPlayer == null) {
            return (currentTool != null && ToolRequirementResolver.isMatchingBoundTool(currentTool, boundToolId))
                    ? currentTool : ItemStack.EMPTY;
        }

        ItemStack tool = serverPlayer.getMainHandItem();
        if (!ToolRequirementResolver.isMatchingBoundTool(tool, boundToolId)
                || !ToolRequirementResolver.hasRemainingDurability(tool)) {
            int slot = ToolRequirementResolver.findMatchingBoundTool(serverPlayer.getInventory(), boundToolId);
            if (slot == -1) {
                String toolName = boundToolId.getPath().replace('_', ' ');
                serverPlayer.sendSystemMessage(
                        PaveletMessages.error("pavelet.hud.no_tool_remaining",
                                "No %s remaining! Construction stopped.", toolName),
                        true);
                return null;
            }
            ItemStack replacement = serverPlayer.getInventory().getItem(slot);
            serverPlayer.getInventory().setItem(slot, serverPlayer.getMainHandItem());
            serverPlayer.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            tool = replacement;
            serverPlayer.sendSystemMessage(
                    PaveletMessages.warn("pavelet.hud.tool_equipped",
                            "Equipped %s (%s dur remaining)",
                            tool.getHoverName().getString(), formatDurability(tool)),
                    true);
        }
        return tool;
    }

    /**
     * Applies 1 point of durability wear to the active tool stack without aborting the current block placement.
     */
    public static void applyToolWear(ServerPlayer serverPlayer, ItemStack toolStack) {
        if (toolStack == null || toolStack.isEmpty()) {
            return;
        }
        DurabilityManager.applyToolDamage(serverPlayer, toolStack, 1, false);
    }

    /**
     * After a block has been placed and its tool broke, attempts to equip a matching replacement tool.
     * Returns true if construction may continue (tool didn't break, replacement equipped, or no work remains),
     * or false if more work remains and no replacement tool exists.
     */
    public static boolean handlePostPlacementBreakage(
            ServerPlayer serverPlayer,
            ItemStack toolStack,
            BlockState currentState,
            BlockState targetState,
            boolean requireToolType,
            Identifier boundToolId,
            boolean hasMoreWork
    ) {
        if (toolStack == null || !toolStack.isEmpty() || serverPlayer == null) {
            return true;
        }

        int slot;
        if (requireToolType) {
            TagKey<Item> tag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
            if (tag == null) {
                return true;
            }
            slot = ToolRequirementResolver.findMatchingTool(serverPlayer.getInventory(), tag);
        } else {
            slot = ToolRequirementResolver.findMatchingBoundTool(serverPlayer.getInventory(), boundToolId);
        }

        if (slot >= 0) {
            ItemStack replacement = serverPlayer.getInventory().getItem(slot);
            serverPlayer.getInventory().setItem(slot, ItemStack.EMPTY);
            serverPlayer.setItemInHand(InteractionHand.MAIN_HAND, replacement);
            serverPlayer.sendSystemMessage(
                    PaveletMessages.warn("pavelet.hud.tool_broke_equipped",
                            "Tool broke! Equipped %s (%s dur remaining)",
                            replacement.getHoverName().getString(), formatDurability(replacement)),
                    true);
            return true;
        }

        if (!hasMoreWork) {
            return true;
        }

        serverPlayer.sendSystemMessage(
                PaveletMessages.error("pavelet.hud.no_matching_tool",
                        "No matching tool remaining! Construction stopped."),
                true);
        return false;
    }

    /**
     * Legacy combined helper preserved for direct callers.
     */
    public static ItemStack applyDurabilityAndHandleBreakage(
            ServerPlayer serverPlayer,
            ItemStack toolStack,
            BlockState currentState,
            BlockState targetState
    ) {
        if (toolStack == null || toolStack.isEmpty()) {
            return toolStack;
        }
        DurabilityManager.applyToolDamage(serverPlayer, toolStack, 1, false);
        if (toolStack.isEmpty() && serverPlayer != null) {
            TagKey<Item> tag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
            if (tag == null) {
                return ItemStack.EMPTY;
            }
            int slot = ToolRequirementResolver.findMatchingTool(serverPlayer.getInventory(), tag);
            if (slot >= 0) {
                ItemStack replacement = serverPlayer.getInventory().getItem(slot);
                serverPlayer.getInventory().setItem(slot, ItemStack.EMPTY);
                serverPlayer.setItemInHand(InteractionHand.MAIN_HAND, replacement);
                toolStack = replacement;
                serverPlayer.sendSystemMessage(
                        PaveletMessages.warn("pavelet.hud.tool_broke_equipped",
                                "Tool broke! Equipped %s (%s dur remaining)",
                                toolStack.getHoverName().getString(), formatDurability(toolStack)),
                        true);
            } else {
                serverPlayer.sendSystemMessage(
                        PaveletMessages.error("pavelet.hud.no_matching_tool",
                                "No matching tool remaining! Construction stopped."),
                        true);
                return null;
            }
        }
        return toolStack;
    }

    private static String formatDurability(ItemStack stack) {
        if (ToolRequirementResolver.isUnbreakable(stack)) {
            return "∞";
        }
        return String.valueOf(ToolRequirementResolver.getRemainingDurability(stack));
    }
}
