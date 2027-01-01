package com.pavelet.economy;

import com.pavelet.compat.CommonCompat;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import org.apache.commons.lang3.math.Fraction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Handles depositing refunded or returned materials back into nested containers
 * (Shulker Boxes and Bundles) inside a player inventory before falling back to loose slots.
 */
public final class ContainerDepositHelper {

    public static final int MAX_CONTAINER_DEPTH = 3;

    private ContainerDepositHelper() {}

    /**
     * Deposits an amount of a specific item into nested containers (Shulker Boxes and Bundles)
     * within the given parent container.
     *
     * @param container parent container (e.g. Player Inventory)
     * @param targetItem the item to deposit
     * @param count the quantity to deposit
     * @return number of items successfully deposited into nested containers
     */
    public static int depositToNestedContainers(Container container, Item targetItem, int count) {
        if (container == null || targetItem == null || targetItem == Items.AIR || count <= 0) {
            return 0;
        }

        int remaining = count;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        boolean containerChanged = false;

        for (int i = 0; i < size && remaining > 0; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                int deposited = depositToItemStack(stack, targetItem, remaining, 1);
                if (deposited > 0) {
                    remaining -= deposited;
                    containerChanged = true;
                }
            }
        }

        if (containerChanged) {
            container.setChanged();
        }

        return count - remaining;
    }

    private static int getMaxStack(Item item) {
        if (item == null) {
            return 64;
        }
        return Math.max(1, item.components().getOrDefault(DataComponents.MAX_STACK_SIZE, 64));
    }

    private static Fraction getPlainItemBundleWeight(Item targetItem) {
        ItemStackTemplate single = new ItemStackTemplate(
                BuiltInRegistries.ITEM.wrapAsHolder(targetItem),
                1,
                DataComponentPatch.EMPTY
        );
        return new BundleContents(List.of(single))
                .weight()
                .result()
                .orElse(Fraction.ONE);
    }

    private static int computeMaxInsertableByWeight(Fraction remainingWeight, Fraction itemWeight) {
        if (remainingWeight == null || itemWeight == null
                || remainingWeight.compareTo(Fraction.ZERO) <= 0
                || itemWeight.compareTo(Fraction.ZERO) <= 0) {
            return 0;
        }
        return Math.max(0, remainingWeight.divideBy(itemWeight).intValue());
    }

    private static int depositToItemStack(ItemStack containerStack, Item targetItem, int maxCount, int depth) {
        if (containerStack == null || containerStack.isEmpty() || maxCount <= 0 || depth > MAX_CONTAINER_DEPTH) {
            return 0;
        }
        // Guard against custom stacked containers to prevent item duplication
        if (containerStack.getCount() != 1) {
            return 0;
        }

        int remaining = maxCount;
        int maxStack = getMaxStack(targetItem);

        // 1. Shulker Box / Container Item (DataComponents.CONTAINER)
        ItemContainerContents containerContents = containerStack.get(DataComponents.CONTAINER);
        if (containerContents != null) {
            int slotCount = CommonCompat.getContainerSlotCount(containerContents, 27);
            NonNullList<ItemStack> items = NonNullList.withSize(slotCount, ItemStack.EMPTY);
            containerContents.copyInto(items);
            boolean changed = false;

            // Pass 1: Add to existing plain matching stacks (never merge into custom-component stacks)
            for (int j = 0; j < items.size() && remaining > 0; j++) {
                ItemStack subStack = items.get(j);
                if (!subStack.isEmpty() && subStack.is(targetItem)
                        && subStack.getComponentsPatch().isEmpty()
                        && subStack.getCount() < maxStack) {
                    int space = maxStack - subStack.getCount();
                    int toAdd = Math.min(space, remaining);
                    subStack.grow(toAdd);
                    remaining -= toAdd;
                    changed = true;
                }
            }

            // Pass 2: Nested containers (Bundles / Nested Shulkers)
            if (depth < MAX_CONTAINER_DEPTH && remaining > 0) {
                for (int j = 0; j < items.size() && remaining > 0; j++) {
                    ItemStack subStack = items.get(j);
                    if (!subStack.isEmpty() && !subStack.is(targetItem)
                            && (subStack.has(DataComponents.CONTAINER) || subStack.has(DataComponents.BUNDLE_CONTENTS))) {
                        int deposited = depositToItemStack(subStack, targetItem, remaining, depth + 1);
                        if (deposited > 0) {
                            remaining -= deposited;
                            changed = true;
                        }
                    }
                }
            }

            // Pass 3: Add into empty slots
            for (int j = 0; j < items.size() && remaining > 0; j++) {
                ItemStack subStack = items.get(j);
                if (subStack.isEmpty()) {
                    int toAdd = Math.min(maxStack, remaining);
                    items.set(j, new ItemStack(targetItem, toAdd));
                    remaining -= toAdd;
                    changed = true;
                }
            }

            if (changed) {
                containerStack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
            }
        }

        // 2. Bundle (DataComponents.BUNDLE_CONTENTS)
        BundleContents bundleContents = containerStack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundleContents != null && remaining > 0) {
            List<ItemStackTemplate> templates = new ArrayList<>();
            for (var template : bundleContents.items()) {
                templates.add(template);
            }
            boolean changed = false;

            boolean canFitDirectly = BundleContents.canItemBeInBundle(new ItemStack(targetItem));
            Fraction currentWeight = bundleContents.weight().result().orElse(Fraction.ONE);
            Fraction remainingWeight = Fraction.ONE.subtract(currentWeight);
            if (remainingWeight.compareTo(Fraction.ZERO) < 0) {
                remainingWeight = Fraction.ZERO;
            }
            Fraction itemWeight = getPlainItemBundleWeight(targetItem);
            int maxByWeight = computeMaxInsertableByWeight(remainingWeight, itemWeight);

            // Pass 1: Add to existing plain matching template (never merge into custom-component entries)
            if (canFitDirectly && maxByWeight > 0) {
                for (int j = 0; j < templates.size() && remaining > 0 && maxByWeight > 0; j++) {
                    var template = templates.get(j);
                    if (template != null && template.item().value() == targetItem
                            && template.components().isEmpty()) {
                        int currentCount = template.count();
                        if (currentCount < maxStack) {
                            int space = maxStack - currentCount;
                            int toAdd = Math.min(space, Math.min(remaining, maxByWeight));
                            if (toAdd > 0) {
                                templates.set(j, new ItemStackTemplate(template.item(), currentCount + toAdd, DataComponentPatch.EMPTY));
                                remaining -= toAdd;
                                remainingWeight = remainingWeight.subtract(itemWeight.multiplyBy(Fraction.getFraction(toAdd, 1)));
                                maxByWeight = computeMaxInsertableByWeight(remainingWeight, itemWeight);
                                changed = true;
                            }
                        }
                    }
                }
            }

            // Pass 2: Nested containers inside bundle (capped by outer bundle remaining weight for nested bundles)
            if (depth < MAX_CONTAINER_DEPTH && remaining > 0) {
                for (int j = 0; j < templates.size() && remaining > 0; j++) {
                    var template = templates.get(j);
                    if (template != null && template.item().value() != targetItem) {
                        ItemStack subStack = new ItemStack(template.item(), template.count());
                        subStack.applyComponents(template.components());
                        boolean isNestedBundle = subStack.has(DataComponents.BUNDLE_CONTENTS);
                        boolean isNestedContainer = subStack.has(DataComponents.CONTAINER);
                        if (isNestedBundle || isNestedContainer) {
                            int nestedBudget = isNestedBundle ? Math.min(remaining, maxByWeight) : remaining;
                            if (nestedBudget <= 0) {
                                continue;
                            }
                            int deposited = depositToItemStack(subStack, targetItem, nestedBudget, depth + 1);
                            if (deposited > 0) {
                                remaining -= deposited;
                                if (isNestedBundle) {
                                    remainingWeight = remainingWeight.subtract(itemWeight.multiplyBy(Fraction.getFraction(deposited, 1)));
                                    maxByWeight = computeMaxInsertableByWeight(remainingWeight, itemWeight);
                                }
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

            // Pass 3: Add new plain template if weight capacity remains
            if (canFitDirectly && remaining > 0 && maxByWeight > 0) {
                int toAdd = Math.min(maxStack, Math.min(remaining, maxByWeight));
                if (toAdd > 0) {
                    templates.add(new ItemStackTemplate(
                            BuiltInRegistries.ITEM.wrapAsHolder(targetItem),
                            toAdd,
                            DataComponentPatch.EMPTY
                    ));
                    remaining -= toAdd;
                    changed = true;
                }
            }

            if (changed) {
                containerStack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(templates));
            }
        }

        return maxCount - remaining;
    }

    /**
     * Refunds a map of materials directly into a generic container (nested containers first, then loose slots).
     * Used as a fallback when no ServerPlayer instance is available.
     */
    public static void refundToContainer(Container container, Map<Item, Integer> materials) {
        if (container == null || materials == null || materials.isEmpty()) {
            return;
        }
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        boolean changed = false;

        for (Map.Entry<Item, Integer> entry : materials.entrySet()) {
            Item item = entry.getKey();
            int total = entry.getValue() != null ? entry.getValue() : 0;
            if (item == null || item == Items.AIR || total <= 0) {
                continue;
            }

            int deposited = depositToNestedContainers(container, item, total);
            int remaining = total - deposited;
            int maxStack = getMaxStack(item);

            for (int i = 0; i < size && remaining > 0; i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && stack.is(item) && stack.getComponentsPatch().isEmpty() && stack.getCount() < maxStack) {
                    int add = Math.min(maxStack - stack.getCount(), remaining);
                    stack.grow(add);
                    remaining -= add;
                    changed = true;
                }
            }
            for (int i = 0; i < size && remaining > 0; i++) {
                if (container.getItem(i).isEmpty()) {
                    int add = Math.min(maxStack, remaining);
                    container.setItem(i, new ItemStack(item, add));
                    remaining -= add;
                    changed = true;
                }
            }
        }

        if (changed) {
            container.setChanged();
        }
    }

    /**
     * Refunds a map of materials to a player, attempting to store items in nested Shulker boxes / Bundles first,
     * then loose player inventory, and dropping any remaining overflow at the player's feet.
     *
     * @param player player to receive refunded materials
     * @param materials map of Item to quantity
     */
    public static void refundToPlayer(Player player, Map<Item, Integer> materials) {
        if (player == null || materials == null || materials.isEmpty()) {
            return;
        }

        for (Map.Entry<Item, Integer> entry : materials.entrySet()) {
            Item item = entry.getKey();
            int total = entry.getValue() != null ? entry.getValue() : 0;
            if (item == null || item == Items.AIR || total <= 0) {
                continue;
            }

            // Attempt to deposit into existing nested Shulker Boxes / Bundles first
            int deposited = depositToNestedContainers(player.getInventory(), item, total);
            int remaining = total - deposited;

            // Deposit remainder into loose player inventory slots
            while (remaining > 0) {
                int stackSize = Math.min(remaining, getMaxStack(item));
                ItemStack stack = new ItemStack(item, stackSize);
                if (!player.getInventory().add(stack)) {
                    // Drop any remaining overflow at the player's location
                    CommonCompat.dropOverflowStack(player, stack);
                }
                remaining -= stackSize;
            }
        }
    }
}
