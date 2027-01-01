package com.pavelet.economy;

import com.pavelet.compat.CommonCompat;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Handles deep inventory and nested container scanning and atomic deductions.
 * Employs a single unified traversal engine for both count and deduct operations.
 */
public final class ContainerDeepScanner {

    private static final Logger LOGGER = LoggerFactory.getLogger(ContainerDeepScanner.class);
    public static final int MAX_CONTAINER_DEPTH = 3;

    private ContainerDeepScanner() {}

    /**
     * Single Source of Truth predicate for construction item eligibility.
     * Prevents custom named, enchanted, or non-empty container items from being consumed as road blocks.
     */
    public static boolean isEligibleBuildingMaterial(ItemStack stack, Item targetItem) {
        if (stack == null || stack.isEmpty() || targetItem == null || targetItem == Items.AIR) {
            return false;
        }
        if (!stack.is(targetItem) && stack.getItem() != targetItem) {
            return false;
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            return false;
        }
        // Note: Minecraft's COMMON_ITEM_COMPONENTS binds ItemEnchantments.EMPTY and ItemLore.EMPTY
        // onto every vanilla ItemStack by default, so we must check whether they are actually non-empty!
        ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
        if (enchantments != null && !enchantments.isEmpty()) {
            return false;
        }
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null && !lore.lines().isEmpty()) {
            return false;
        }
        if (stack.has(DataComponents.CONTAINER)) {
            ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
            if (contents != null) {
                for (var template : contents.nonEmptyItems()) {
                    if (template != null && template.count() > 0) return false;
                }
            }
        }
        return true;
    }

    /**
     * Returns the number of storage slots eligible for scanning in a container.
     * For player inventories, excludes armor, offhand, body, and saddle equipment slots.
     */
    public static int getScannableSlotCount(Container container) {
        if (container == null) {
            return 0;
        }
        if (container instanceof Inventory) {
            return Math.min(container.getContainerSize(), Inventory.INVENTORY_SIZE);
        }
        return container.getContainerSize();
    }

    /**
     * Unified single traversal engine for counting and deducting materials.
     */
    public static int traverseContainer(Container container, Item targetItem, int maxNeeded, boolean mutate) {
        if (container == null || targetItem == null || targetItem == Items.AIR || maxNeeded <= 0) {
            return 0;
        }

        int remaining = maxNeeded;
        int totalProcessed = 0;
        int size = getScannableSlotCount(container);
        boolean containerChanged = false;

        // Tier 1: Loose inventory slots
        for (int i = 0; i < size && remaining > 0; i++) {
            ItemStack stack = container.getItem(i);
            if (isEligibleBuildingMaterial(stack, targetItem)) {
                int take = Math.min(stack.getCount(), remaining);
                totalProcessed += take;
                remaining -= take;
                if (mutate) {
                    stack.shrink(take);
                    if (stack.isEmpty()) container.setItem(i, ItemStack.EMPTY);
                    containerChanged = true;
                }
            }
        }

        // Tier 2 & 3: Nested container items (Shulker Boxes, Bundles)
        for (int i = 0; i < size && remaining > 0; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                int taken = traverseItemStack(stack, targetItem, remaining, mutate, 1);
                if (taken > 0) {
                    totalProcessed += taken;
                    remaining -= taken;
                    if (mutate) containerChanged = true;
                }
            }
        }

        if (mutate && containerChanged) {
            container.setChanged();
        }

        return totalProcessed;
    }

    private static int traverseItemStack(ItemStack containerStack, Item targetItem, int maxNeeded, boolean mutate, int depth) {
        if (containerStack == null || containerStack.isEmpty() || maxNeeded <= 0 || depth > MAX_CONTAINER_DEPTH) {
            return 0;
        }
        // Guard against custom stacked containers to prevent duplication or cross-stack corruption
        if (containerStack.getCount() != 1) {
            return 0;
        }

        int remaining = maxNeeded;
        int totalProcessed = 0;

        // 1. Shulker Box / Container Item (DataComponents.CONTAINER)
        ItemContainerContents containerContents = containerStack.get(DataComponents.CONTAINER);
        if (containerContents != null) {
            int slotCount = CommonCompat.getContainerSlotCount(containerContents, 27);
            NonNullList<ItemStack> items = NonNullList.withSize(slotCount, ItemStack.EMPTY);
            containerContents.copyInto(items);
            boolean changed = false;

            for (int j = 0; j < items.size() && remaining > 0; j++) {
                ItemStack subStack = items.get(j);
                if (isEligibleBuildingMaterial(subStack, targetItem)) {
                    int take = Math.min(subStack.getCount(), remaining);
                    totalProcessed += take;
                    remaining -= take;
                    if (mutate) {
                        subStack.shrink(take);
                        if (subStack.isEmpty()) items.set(j, ItemStack.EMPTY);
                        changed = true;
                    }
                } else if (!subStack.isEmpty() && (subStack.has(DataComponents.CONTAINER) || subStack.has(DataComponents.BUNDLE_CONTENTS))) {
                    int subTaken = traverseItemStack(subStack, targetItem, remaining, mutate, depth + 1);
                    if (subTaken > 0) {
                        totalProcessed += subTaken;
                        remaining -= subTaken;
                        if (mutate) changed = true;
                    }
                }
            }

            if (mutate && changed) {
                containerStack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
            }
        }

        // 2. Bundle (DataComponents.BUNDLE_CONTENTS)
        BundleContents bundleContents = containerStack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundleContents != null && remaining > 0) {
            List<ItemStackTemplate> templates = new ArrayList<>();
            for (var template : bundleContents.items()) templates.add(template);
            boolean changed = false;

            for (int j = 0; j < templates.size() && remaining > 0; j++) {
                var template = templates.get(j);
                if (template != null) {
                    ItemStack subStack = new ItemStack(template.item(), template.count());
                    subStack.applyComponents(template.components());

                    if (isEligibleBuildingMaterial(subStack, targetItem)) {
                        int take = Math.min(subStack.getCount(), remaining);
                        totalProcessed += take;
                        remaining -= take;
                        if (mutate) {
                            int newCount = subStack.getCount() - take;
                            if (newCount <= 0) {
                                templates.remove(j);
                                j--;
                            } else {
                                templates.set(j, new ItemStackTemplate(template.item(), newCount, template.components()));
                            }
                            changed = true;
                        }
                    } else if (!subStack.isEmpty() && (subStack.has(DataComponents.CONTAINER) || subStack.has(DataComponents.BUNDLE_CONTENTS))) {
                        int subTaken = traverseItemStack(subStack, targetItem, remaining, mutate, depth + 1);
                        if (subTaken > 0) {
                            totalProcessed += subTaken;
                            remaining -= subTaken;
                            if (mutate) {
                                templates.set(j, new ItemStackTemplate(
                                        BuiltInRegistries.ITEM.wrapAsHolder(subStack.getItem()),
                                        subStack.getCount(),
                                        subStack.getComponentsPatch()
                                ));
                                changed = true;
                            }
                        }
                    }
                }
            }

            if (mutate && changed) {
                containerStack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(templates));
            }
        }

        return totalProcessed;
    }

    public static int countItem(Player player, Item item) {
        return (player == null || item == null || item == Items.AIR) ? 0 : countItem(player.getInventory(), item);
    }

    public static int countItem(Container container, Item item) {
        return traverseContainer(container, item, Integer.MAX_VALUE, false);
    }

    public static boolean deductMaterial(Player player, Item item, int count) {
        if (count <= 0 || item == null || item == Items.AIR) return true;
        if (player == null) return false;
        if (player.isCreative() || player.getAbilities().instabuild) return true;
        return deductMaterial(player.getInventory(), item, count);
    }

    public static boolean deductMaterial(Container container, Item item, int count) {
        if (count <= 0 || item == null || item == Items.AIR) return true;
        if (container == null) return false;
        int available = countItem(container, item);
        if (available < count) return false;
        int deducted = traverseContainer(container, item, count, true);
        return deducted == count;
    }

    public static boolean deductBatch(Player player, Map<Item, Integer> items) {
        if (items == null || items.isEmpty()) return true;
        if (player == null) return false;
        if (player.isCreative() || player.getAbilities().instabuild) return true;
        return deductBatch(player.getInventory(), items);
    }

    /**
     * Transactionally deducts multiple item types from a container using a Two-Phase Commit gate.
     * Enforces hard-fail sanity checks if deducted quantity does not match required amount.
     */
    public static boolean deductBatch(Container container, Map<Item, Integer> items) {
        if (items == null || items.isEmpty()) return true;
        if (container == null) return false;

        // Dry-run check all required items upfront (all-or-nothing gate)
        for (Map.Entry<Item, Integer> entry : items.entrySet()) {
            Item item = entry.getKey();
            int count = entry.getValue() != null ? entry.getValue() : 0;
            if (count > 0 && item != null && item != Items.AIR) {
                int available = countItem(container, item);
                if (available < count) return false; // Abort immediately: 0 items mutated
            }
        }

        // SNAPSHOT: Create deep copy of scannable container state before any mutation
        int size = getScannableSlotCount(container);
        List<ItemStack> snapshot = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            snapshot.add(stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
        }

        // Execute atomic deduction with hard-fail sanity checks and rollback
        for (Map.Entry<Item, Integer> entry : items.entrySet()) {
            Item item = entry.getKey();
            int count = entry.getValue() != null ? entry.getValue() : 0;
            if (count > 0 && item != null && item != Items.AIR) {
                int deducted = traverseContainer(container, item, count, true);
                if (deducted != count) {
                    LOGGER.error("[Pavelet] FATAL deduction anomaly: expected {} of {}, but deducted {}. Rolling back container snapshot...", count, item, deducted);
                    // RESTORE: Rollback entire container to pre-transaction snapshot
                    for (int i = 0; i < size; i++) {
                        ItemStack restoredStack = snapshot.get(i);
                        container.setItem(i, restoredStack.isEmpty() ? ItemStack.EMPTY : restoredStack.copy());
                    }
                    container.setChanged();
                    return false; // Hard-fail: transaction aborted and 100% rolled back
                }
            }
        }
        return true;
    }
}
