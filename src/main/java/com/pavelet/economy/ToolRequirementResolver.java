package com.pavelet.economy;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Maps block mutations to their required tool type and provides
 * inventory scanning for tool durability pooling across all vanilla biomes.
 */
public final class ToolRequirementResolver {

    /** Effective durability sentinel for unbreakable tools (avoids int overflow when summing). */
    public static final int UNBREAKABLE_DURABILITY = 1_000_000;

    /** Summary label key used when requireCorrectToolType is disabled and any mining tool is accepted. */
    public static final String GENERIC_TOOL_TYPE = "tools";

    private ToolRequirementResolver() {}

    /**
     * Determines which tool tag is required to perform a block mutation.
     *
     * @param currentState existing block state in the world
     * @param targetState  desired new block state
     * @return the required tool item tag, or null if no tool is needed
     */
    public static TagKey<Item> getRequiredToolTag(BlockState currentState, BlockState targetState) {
        if (targetState == null || targetState.isAir()) {
            return null;
        }
        if (currentState != null && currentState.equals(targetState)) {
            return null;
        }
        if (targetState.is(Blocks.DIRT_PATH)
                && currentState != null
                && InventoryValidator.isConvertibleToDirtPath(currentState)) {
            return ItemTags.SHOVELS;
        }
        if (currentState != null && !currentState.isAir()) {
            if (isShovelBlock(currentState)) {
                return ItemTags.SHOVELS;
            }
            if (isPickaxeBlock(currentState)) {
                return ItemTags.PICKAXES;
            }
            if (isAxeBlock(currentState)) {
                return ItemTags.AXES;
            }
            if (isHoeBlock(currentState)) {
                return ItemTags.HOES;
            }
            return null;
        }
        if (isPickaxeBlock(targetState)) {
            return ItemTags.PICKAXES;
        }
        if (isShovelBlock(targetState)) {
            return ItemTags.SHOVELS;
        }
        if (isHoeBlock(targetState)) {
            return ItemTags.HOES;
        }
        return null;
    }

    /**
     * Finds the inventory slot containing a tool matching the given tag
     * with the largest remaining durability (> 0). Unbreakable tools take highest priority.
     *
     * @return slot index, or -1 if no matching tool found
     */
    public static int findMatchingTool(Container container, TagKey<Item> toolTag) {
        if (container == null || toolTag == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestDurability = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && isMatchingTool(stack, toolTag)) {
                int remaining = getRemainingDurability(stack);
                if (remaining > bestDurability) {
                    bestDurability = remaining;
                    bestSlot = i;
                }
            }
        }
        return bestSlot;
    }

    /**
     * Counts total remaining durability across all tools matching the given tag.
     */
    public static int countTotalDurability(Container container, TagKey<Item> toolTag) {
        if (container == null || toolTag == null) {
            return 0;
        }
        long total = 0L;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && isMatchingTool(stack, toolTag)) {
                total += getRemainingDurability(stack);
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Counts the number of tools matching the given tag in the container. */
    public static int countTools(Container container, TagKey<Item> toolTag) {
        if (container == null || toolTag == null) {
            return 0;
        }
        int count = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && isMatchingTool(stack, toolTag)) {
                count++;
            }
        }
        return count;
    }

    /** Checks whether an item stack matches a tool tag with fallback for unbound test environments. */
    public static boolean isMatchingTool(ItemStack stack, TagKey<Item> toolTag) {
        if (stack == null || stack.isEmpty() || toolTag == null) {
            return false;
        }
        if (stack.is(toolTag)) {
            return true;
        }
        Item item = stack.getItem();
        if (toolTag.equals(ItemTags.SHOVELS)) {
            return item == Items.WOODEN_SHOVEL
                    || item == Items.STONE_SHOVEL
                    || item == Items.COPPER_SHOVEL
                    || item == Items.IRON_SHOVEL
                    || item == Items.GOLDEN_SHOVEL
                    || item == Items.DIAMOND_SHOVEL
                    || item == Items.NETHERITE_SHOVEL;
        }
        if (toolTag.equals(ItemTags.PICKAXES)) {
            return item == Items.WOODEN_PICKAXE
                    || item == Items.STONE_PICKAXE
                    || item == Items.COPPER_PICKAXE
                    || item == Items.IRON_PICKAXE
                    || item == Items.GOLDEN_PICKAXE
                    || item == Items.DIAMOND_PICKAXE
                    || item == Items.NETHERITE_PICKAXE;
        }
        if (toolTag.equals(ItemTags.AXES)) {
            return item == Items.WOODEN_AXE
                    || item == Items.STONE_AXE
                    || item == Items.COPPER_AXE
                    || item == Items.IRON_AXE
                    || item == Items.GOLDEN_AXE
                    || item == Items.DIAMOND_AXE
                    || item == Items.NETHERITE_AXE;
        }
        if (toolTag.equals(ItemTags.HOES)) {
            return item == Items.WOODEN_HOE
                    || item == Items.STONE_HOE
                    || item == Items.COPPER_HOE
                    || item == Items.IRON_HOE
                    || item == Items.GOLDEN_HOE
                    || item == Items.DIAMOND_HOE
                    || item == Items.NETHERITE_HOE;
        }
        return false;
    }

    /**
     * Checks whether a stack is any eligible digging/mining tool (shovel, pickaxe, axe, hoe, or damageable bound tool).
     * Excludes unrelated damageable items such as swords, bows, or armor unless explicitly bound as the Pavelet tool.
     */
    public static boolean isAnyMiningTool(ItemStack stack, Identifier boundToolId) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (isMatchingTool(stack, ItemTags.SHOVELS)
                || isMatchingTool(stack, ItemTags.PICKAXES)
                || isMatchingTool(stack, ItemTags.AXES)
                || isMatchingTool(stack, ItemTags.HOES)) {
            return true;
        }
        return isMatchingBoundTool(stack, boundToolId) && isDamageableOrUnbreakable(stack);
    }

    /** Returns true if the stack has the UNBREAKABLE data component. */
    public static boolean isUnbreakable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(DataComponents.UNBREAKABLE);
    }

    /** Returns true if the stack can take durability wear or is an unbreakable tool. */
    public static boolean isDamageableOrUnbreakable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && (stack.isDamageableItem() || isUnbreakable(stack));
    }

    /** Returns remaining durability for a tool stack (UNBREAKABLE_DURABILITY if unbreakable). */
    public static int getRemainingDurability(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        if (isUnbreakable(stack)) {
            return UNBREAKABLE_DURABILITY;
        }
        if (!stack.isDamageableItem()) {
            return 0;
        }
        return Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
    }

    /** Returns true if the tool has remaining durability (or is unbreakable). */
    public static boolean hasRemainingDurability(ItemStack stack) {
        return getRemainingDurability(stack) > 0;
    }

    /** Checks whether an item stack matches the specified bound tool ID. */
    public static boolean isMatchingBoundTool(ItemStack stack, Identifier boundToolId) {
        if (stack == null || stack.isEmpty() || boundToolId == null) {
            return false;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(boundToolId);
    }

    /**
     * Checks whether the player's bound tool item is damageable (or an unbreakable tool).
     * Non-damageable bound items like minecraft:stick return false (0 durability wear).
     */
    public static boolean isBoundToolDamageable(Container container, Identifier boundToolId) {
        if (boundToolId == null) {
            return false;
        }
        if (container != null) {
            int size = ContainerDeepScanner.getScannableSlotCount(container);
            for (int i = 0; i < size; i++) {
                ItemStack stack = container.getItem(i);
                if (isMatchingBoundTool(stack, boundToolId) && isDamageableOrUnbreakable(stack)) {
                    return true;
                }
            }
        }
        if (!BuiltInRegistries.ITEM.containsKey(boundToolId)) {
            return false;
        }
        Item item = BuiltInRegistries.ITEM.getValue(boundToolId);
        if (item == null || item == Items.AIR) {
            return false;
        }
        try {
            ItemStack probe = new ItemStack(item);
            if (isDamageableOrUnbreakable(probe)) {
                return true;
            }
        } catch (Throwable ignored) {
            // Unbound component fallback in standalone unit tests
        }
        return isKnownVanillaToolItem(item);
    }

    private static boolean isKnownVanillaToolItem(Item item) {
        return item == Items.WOODEN_SHOVEL || item == Items.STONE_SHOVEL || item == Items.COPPER_SHOVEL
                || item == Items.IRON_SHOVEL || item == Items.GOLDEN_SHOVEL || item == Items.DIAMOND_SHOVEL
                || item == Items.NETHERITE_SHOVEL
                || item == Items.WOODEN_PICKAXE || item == Items.STONE_PICKAXE || item == Items.COPPER_PICKAXE
                || item == Items.IRON_PICKAXE || item == Items.GOLDEN_PICKAXE || item == Items.DIAMOND_PICKAXE
                || item == Items.NETHERITE_PICKAXE
                || item == Items.WOODEN_AXE || item == Items.STONE_AXE || item == Items.COPPER_AXE
                || item == Items.IRON_AXE || item == Items.GOLDEN_AXE || item == Items.DIAMOND_AXE
                || item == Items.NETHERITE_AXE
                || item == Items.WOODEN_HOE || item == Items.STONE_HOE || item == Items.COPPER_HOE
                || item == Items.IRON_HOE || item == Items.GOLDEN_HOE || item == Items.DIAMOND_HOE
                || item == Items.NETHERITE_HOE;
    }

    /**
     * Finds the inventory slot containing any eligible mining/bound tool with the largest remaining durability (> 0).
     */
    public static int findMatchingAnyTool(Container container, Identifier boundToolId) {
        if (container == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestDurability = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isAnyMiningTool(stack, boundToolId)) {
                int remaining = getRemainingDurability(stack);
                if (remaining > bestDurability) {
                    bestDurability = remaining;
                    bestSlot = i;
                }
            }
        }
        return bestSlot;
    }

    /** Counts total remaining durability across all eligible mining/bound tools in the container. */
    public static int countAnyMiningToolDurability(Container container, Identifier boundToolId) {
        if (container == null) {
            return 0;
        }
        long total = 0L;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isAnyMiningTool(stack, boundToolId)) {
                total += getRemainingDurability(stack);
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Counts the number of eligible mining/bound tools in the container. */
    public static int countAnyMiningTools(Container container, Identifier boundToolId) {
        if (container == null) {
            return 0;
        }
        int count = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isAnyMiningTool(stack, boundToolId)) {
                count++;
            }
        }
        return count;
    }

    /** Finds the inventory slot containing the player's bound tool with the largest remaining durability (> 0). */
    public static int findMatchingBoundTool(Container container, Identifier boundToolId) {
        if (container == null || boundToolId == null) {
            return -1;
        }
        int bestSlot = -1;
        int bestDurability = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isMatchingBoundTool(stack, boundToolId)) {
                int remaining = getRemainingDurability(stack);
                if (remaining > bestDurability) {
                    bestDurability = remaining;
                    bestSlot = i;
                }
            }
        }
        return bestSlot;
    }

    /** Counts total remaining durability across all stacks matching the player's bound tool. */
    public static int countBoundToolDurability(Container container, Identifier boundToolId) {
        if (container == null || boundToolId == null) {
            return 0;
        }
        long total = 0L;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isMatchingBoundTool(stack, boundToolId)) {
                total += getRemainingDurability(stack);
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Counts the number of stacks matching the player's bound tool in the container. */
    public static int countBoundTools(Container container, Identifier boundToolId) {
        if (container == null || boundToolId == null) {
            return 0;
        }
        int count = 0;
        int size = ContainerDeepScanner.getScannableSlotCount(container);
        for (int i = 0; i < size; i++) {
            ItemStack stack = container.getItem(i);
            if (isMatchingBoundTool(stack, boundToolId)) {
                count++;
            }
        }
        return count;
    }

    /** Summary of tool durability available vs needed for a given tool type. */
    public record ToolDurabilitySummary(
            String toolType,
            int durabilityNeeded,
            int durabilityAvailable,
            int toolCount
    ) {
        public int deficit() {
            return Math.max(0, durabilityNeeded - durabilityAvailable);
        }
        public boolean isSufficient() {
            return durabilityAvailable >= durabilityNeeded;
        }
    }

    private static boolean isPickaxeBlock(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.TERRACOTTA)
                || state.is(BlockTags.ICE)) {
            return true;
        }
        return state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
                || state.is(Blocks.SMOOTH_STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.COBBLED_DEEPSLATE)
                || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE) || state.is(Blocks.GRANITE) || state.is(Blocks.TUFF)
                || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK)
                || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.MOSSY_STONE_BRICKS) || state.is(Blocks.CRACKED_STONE_BRICKS)
                || state.is(Blocks.SANDSTONE) || state.is(Blocks.SMOOTH_SANDSTONE) || state.is(Blocks.CUT_SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.SMOOTH_RED_SANDSTONE) || state.is(Blocks.CUT_RED_SANDSTONE)
                || state.is(Blocks.PACKED_MUD)
                || state.is(Blocks.TERRACOTTA) || isDyedTerracotta(state)
                || state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE)
                || state.is(Blocks.NETHERRACK) || state.is(Blocks.CRIMSON_NYLIUM) || state.is(Blocks.WARPED_NYLIUM)
                || state.is(Blocks.BASALT) || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.BLACKSTONE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.END_STONE);
    }

    private static boolean isDyedTerracotta(BlockState state) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && id.getPath().endsWith("_terracotta");
    }

    private static boolean isShovelBlock(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)) {
            return true;
        }
        return state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.PODZOL)
                || state.is(Blocks.MYCELIUM) || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND)
                || state.is(Blocks.MUD) || state.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || state.is(Blocks.CLAY) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)
                || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND) || state.is(Blocks.SUSPICIOUS_SAND)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.SUSPICIOUS_GRAVEL);
    }

    private static boolean isAxeBlock(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS)) {
            return true;
        }
        return state.is(Blocks.OAK_PLANKS) || state.is(Blocks.SPRUCE_PLANKS)
                || state.is(Blocks.BIRCH_PLANKS) || state.is(Blocks.JUNGLE_PLANKS)
                || state.is(Blocks.ACACIA_PLANKS) || state.is(Blocks.DARK_OAK_PLANKS)
                || state.is(Blocks.MANGROVE_PLANKS) || state.is(Blocks.CHERRY_PLANKS)
                || state.is(Blocks.BAMBOO_PLANKS) || state.is(Blocks.OAK_LOG)
                || state.is(Blocks.SPRUCE_LOG) || state.is(Blocks.BIRCH_LOG);
    }

    private static boolean isHoeBlock(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            return true;
        }
        return state.is(Blocks.SCULK) || state.is(Blocks.SCULK_CATALYST) || state.is(Blocks.MOSS_BLOCK);
    }
}
