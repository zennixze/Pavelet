package com.pavelet.core.generator;

import com.pavelet.economy.ContainerDeepScanner;
import com.pavelet.economy.DurabilityManager;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.util.PaveletMessages;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Manages tool validation, in-place highest-durability inventory tool selection,
 * and durability consumption during path execution without displacing the player's main-hand item.
 */
public final class PathTaskToolHelper {

    private PathTaskToolHelper() {
        // Utility class
    }

    /**
     * Selects a tool matching the required block tool tag directly from the player's inventory (0-35),
     * preferring the tool with the largest remaining durability without moving items out of the main hand.
     * Returns null if a tool is required but none with remaining durability exists (caller pauses cleanly).
     */
    public static ItemStack ensureMatchingTool(
            ServerPlayer serverPlayer,
            ItemStack currentTool,
            BlockState currentState,
            BlockState targetState
    ) {
        return selectBestToolForTag(serverPlayer, currentState, targetState, null);
    }

    /**
     * Selects a tool matching the required block tool tag directly from the player's inventory (0-35)
     * without displacing the player's main-hand item. Keeps using {@code activeToolRef} while it remains
     * present in inventory with remaining durability to prevent ping-ponging between equal-durability tools;
     * otherwise selects the matching tool with the largest remaining durability.
     * Returns null if no matching tool with remaining durability exists.
     */
    public static ItemStack selectBestToolForTag(
            ServerPlayer serverPlayer,
            BlockState currentState,
            BlockState targetState,
            ItemStack activeToolRef
    ) {
        if (serverPlayer == null) {
            return activeToolRef != null ? activeToolRef : ItemStack.EMPTY;
        }
        TagKey<Item> requiredTag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
        if (requiredTag == null) {
            return ItemStack.EMPTY;
        }

        Container inv = serverPlayer.getInventory();
        if (isActiveToolStillUsable(inv, activeToolRef)
                && ToolRequirementResolver.isMatchingTool(activeToolRef, requiredTag)) {
            return activeToolRef;
        }

        int bestSlot = ToolRequirementResolver.findMatchingTool(inv, requiredTag);
        if (bestSlot == -1) {
            return null;
        }
        ItemStack selected = inv.getItem(bestSlot);
        notifyUsingTool(serverPlayer, selected);
        return selected;
    }

    /**
     * Selects any eligible mining/bound tool directly from the player's inventory when requireCorrectToolType is false.
     * Returns ItemStack.EMPTY if the bound tool is non-damageable (0 wear), or null if no durable tool remains.
     */
    public static ItemStack ensureMatchingBoundTool(
            ServerPlayer serverPlayer,
            ItemStack currentTool,
            Identifier boundToolId
    ) {
        return selectBestAnyTool(serverPlayer, boundToolId, null);
    }

    /**
     * Selects any eligible mining/bound tool (shovel, pickaxe, axe, hoe, or damageable bound tool) directly from
     * inventory (0-35) without displacing main hand, keeping {@code activeToolRef} while still usable or picking
     * the tool with the largest remaining durability.
     * Returns ItemStack.EMPTY if the bound tool is non-damageable (0 wear), or null if no durable tool remains.
     */
    public static ItemStack selectBestAnyTool(
            ServerPlayer serverPlayer,
            Identifier boundToolId,
            ItemStack activeToolRef
    ) {
        if (boundToolId != null
                && !ToolRequirementResolver.isBoundToolDamageable(
                        serverPlayer != null ? serverPlayer.getInventory() : null, boundToolId)) {
            return ItemStack.EMPTY;
        }
        if (serverPlayer == null) {
            return (activeToolRef != null && ToolRequirementResolver.isAnyMiningTool(activeToolRef, boundToolId))
                    ? activeToolRef : ItemStack.EMPTY;
        }

        Container inv = serverPlayer.getInventory();
        if (isActiveToolStillUsable(inv, activeToolRef)
                && ToolRequirementResolver.isAnyMiningTool(activeToolRef, boundToolId)) {
            return activeToolRef;
        }

        int bestSlot = ToolRequirementResolver.findMatchingAnyTool(inv, boundToolId);
        if (bestSlot == -1) {
            return null;
        }
        ItemStack selected = inv.getItem(bestSlot);
        notifyUsingTool(serverPlayer, selected);
        return selected;
    }

    private static boolean isActiveToolStillUsable(Container inv, ItemStack activeToolRef) {
        if (inv == null || activeToolRef == null || activeToolRef.isEmpty()
                || !ToolRequirementResolver.hasRemainingDurability(activeToolRef)) {
            return false;
        }
        int size = ContainerDeepScanner.getScannableSlotCount(inv);
        for (int i = 0; i < size; i++) {
            if (inv.getItem(i) == activeToolRef) {
                return true;
            }
        }
        return false;
    }

    private static void notifyUsingTool(ServerPlayer serverPlayer, ItemStack selected) {
        if (serverPlayer == null || selected == null || selected.isEmpty()) {
            return;
        }
        serverPlayer.sendSystemMessage(
                PaveletMessages.warn("pavelet.hud.tool_equipped",
                        "Using %s (%s dur remaining)",
                        selected.getHoverName().getString(), formatDurability(selected)),
                true);
    }

    /**
     * Applies 1 point of durability wear to the active tool stack in-place without aborting the current block placement.
     */
    public static void applyToolWear(ServerPlayer serverPlayer, ItemStack toolStack) {
        if (toolStack == null || toolStack.isEmpty()) {
            return;
        }
        DurabilityManager.applyToolDamage(serverPlayer, toolStack, 1, false);
        if (serverPlayer != null) {
            Container inv = serverPlayer.getInventory();
            if (toolStack.isEmpty()) {
                int size = ContainerDeepScanner.getScannableSlotCount(inv);
                for (int i = 0; i < size; i++) {
                    if (inv.getItem(i) == toolStack) {
                        inv.setItem(i, ItemStack.EMPTY);
                        break;
                    }
                }
            }
            inv.setChanged();
        }
    }

    /**
     * After a block has been placed and its tool broke, attempts to select the next highest-durability replacement
     * in inventory without displacing main hand.
     * Returns the replacement stack if found, ItemStack.EMPTY if no work remains (or tool did not break),
     * or null if more work remains and no replacement exists (caller pauses cleanly).
     */
    public static ItemStack findPostPlacementReplacement(
            ServerPlayer serverPlayer,
            ItemStack toolStack,
            BlockState currentState,
            BlockState targetState,
            boolean requireToolType,
            Identifier boundToolId,
            boolean hasMoreWork
    ) {
        if (toolStack == null || !toolStack.isEmpty() || serverPlayer == null) {
            return toolStack != null ? toolStack : ItemStack.EMPTY;
        }

        int slot;
        if (requireToolType) {
            TagKey<Item> tag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
            if (tag == null) {
                return ItemStack.EMPTY;
            }
            slot = ToolRequirementResolver.findMatchingTool(serverPlayer.getInventory(), tag);
        } else {
            slot = ToolRequirementResolver.findMatchingAnyTool(serverPlayer.getInventory(), boundToolId);
        }

        if (slot >= 0) {
            ItemStack replacement = serverPlayer.getInventory().getItem(slot);
            serverPlayer.sendSystemMessage(
                    PaveletMessages.warn("pavelet.hud.tool_broke_equipped",
                            "Tool broke! Using %s (%s dur remaining)",
                            replacement.getHoverName().getString(), formatDurability(replacement)),
                    true);
            return replacement;
        }

        return hasMoreWork ? null : ItemStack.EMPTY;
    }

    /**
     * Backwards-compatible boolean wrapper around {@link #findPostPlacementReplacement}.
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
        return findPostPlacementReplacement(
                serverPlayer, toolStack, currentState, targetState, requireToolType, boundToolId, hasMoreWork) != null;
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
        applyToolWear(serverPlayer, toolStack);
        if (toolStack.isEmpty() && serverPlayer != null) {
            return findPostPlacementReplacement(
                    serverPlayer, toolStack, currentState, targetState, true, null, true);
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
