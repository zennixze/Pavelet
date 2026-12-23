package com.pavelet.client.gui;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Static helper utilities for block resolution, filtering, and pagination in {@link BlockPickerScreen}.
 */
public final class BlockPickerHelper {

    private static final Map<Identifier, ItemStack> ITEM_STACK_CACHE = new HashMap<>();

    private static final Set<String> EXCLUDED_BLOCK_PATHS = Set.of(
            "air", "void_air", "cave_air",
            "moving_piston", "piston_head",
            "bubble_column", "end_gateway", "end_portal", "nether_portal",
            "structure_void", "light",
            "water", "lava", "fire", "soul_fire",
            "bedrock", "barrier",
            "command_block", "chain_command_block", "repeating_command_block",
            "structure_block", "jigsaw",
            "spawner", "trial_spawner", "vault",
            "end_portal_frame", "reinforced_deepslate",
            "dragon_egg", "budding_amethyst",
            "frosted_ice", "powder_snow", "farmland",
            "tnt", "respawn_anchor", "petrified_oak_slab",
            "test_block", "test_instance_block"
    );

    private BlockPickerHelper() {}

    public static ItemStack getStackForBlock(Identifier blockId) {
        if (blockId == null) return ItemStack.EMPTY;
        ItemStack cached = ITEM_STACK_CACHE.get(blockId);
        if (cached != null) {
            return cached;
        }

        ItemStack resolved = resolveStack(blockId);
        ITEM_STACK_CACHE.put(blockId, resolved);
        return resolved;
    }

    private static ItemStack createItemStack(Item item, Identifier fallbackId) {
        if (item == null || item == Items.AIR) return ItemStack.EMPTY;
        try {
            ItemStack stack;
            if (item.builtInRegistryHolder().areComponentsBound()) {
                stack = new ItemStack(item);
            } else {
                stack = new ItemStack(Holder.direct(item));
            }
            if (stack.get(DataComponents.ITEM_MODEL) == null) {
                Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
                stack.set(DataComponents.ITEM_MODEL, (itemId != null && !itemId.getPath().equals("air")) ? itemId : fallbackId);
            }
            return stack;
        } catch (Throwable t) {
            try {
                ItemStack stack = new ItemStack(Holder.direct(item));
                Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
                stack.set(DataComponents.ITEM_MODEL, (itemId != null && !itemId.getPath().equals("air")) ? itemId : fallbackId);
                return stack;
            } catch (Throwable ignored) {
                return ItemStack.EMPTY;
            }
        }
    }

    private static ItemStack resolveStack(Identifier blockId) {
        String path = blockId.getPath();

        // 1. Direct block-to-item mapping
        try {
            Block block = BuiltInRegistries.BLOCK.getValue(blockId);
            if (block != null && block.asItem() != null && block.asItem() != Items.AIR) {
                return createItemStack(block.asItem(), blockId);
            }
            var item = BuiltInRegistries.ITEM.getValue(blockId);
            if (item != null && item != Items.AIR) {
                return createItemStack(item, blockId);
            }
        } catch (Exception ignored) {}

        // 2. Normalized aliases for blocks without direct single items
        if (path.equals("dirt_path") || path.equals("farmland")) {
            return createItemStack(Items.DIRT, Identifier.fromNamespaceAndPath("minecraft", "dirt"));
        }
        if (path.endsWith("_wall_sign")) {
            String signPath = path.substring(0, path.length() - 10) + "_sign";
            Identifier signId = Identifier.fromNamespaceAndPath(blockId.getNamespace(), signPath);
            var signItem = BuiltInRegistries.ITEM.getValue(signId);
            if (signItem != null && signItem != Items.AIR) return createItemStack(signItem, signId);
        }
        if (path.endsWith("_wall_hanging_sign")) {
            String signPath = path.substring(0, path.length() - 18) + "_hanging_sign";
            Identifier signId = Identifier.fromNamespaceAndPath(blockId.getNamespace(), signPath);
            var signItem = BuiltInRegistries.ITEM.getValue(signId);
            if (signItem != null && signItem != Items.AIR) return createItemStack(signItem, signId);
        }
        if (path.endsWith("_wall_torch")) {
            String torchPath = path.substring(0, path.length() - 11) + "_torch";
            Identifier torchId = Identifier.fromNamespaceAndPath(blockId.getNamespace(), torchPath);
            var torchItem = BuiltInRegistries.ITEM.getValue(torchId);
            if (torchItem != null && torchItem != Items.AIR) return createItemStack(torchItem, torchId);
        }
        if (path.startsWith("potted_")) {
            return createItemStack(Items.FLOWER_POT, Identifier.fromNamespaceAndPath("minecraft", "flower_pot"));
        }
        if (path.equals("water")) return createItemStack(Items.WATER_BUCKET, Identifier.fromNamespaceAndPath("minecraft", "water_bucket"));
        if (path.equals("lava")) return createItemStack(Items.LAVA_BUCKET, Identifier.fromNamespaceAndPath("minecraft", "lava_bucket"));
        if (path.equals("sweet_berry_bush")) return createItemStack(Items.SWEET_BERRIES, Identifier.fromNamespaceAndPath("minecraft", "sweet_berries"));
        if (path.equals("cocoa")) return createItemStack(Items.COCOA_BEANS, Identifier.fromNamespaceAndPath("minecraft", "cocoa_beans"));
        if (path.equals("bamboo_sapling")) return createItemStack(Items.BAMBOO, Identifier.fromNamespaceAndPath("minecraft", "bamboo"));
        if (path.equals("carrots")) return createItemStack(Items.CARROT, Identifier.fromNamespaceAndPath("minecraft", "carrot"));
        if (path.equals("potatoes")) return createItemStack(Items.POTATO, Identifier.fromNamespaceAndPath("minecraft", "potato"));
        if (path.equals("beetroots")) return createItemStack(Items.BEETROOT, Identifier.fromNamespaceAndPath("minecraft", "beetroot"));

        return ItemStack.EMPTY;
    }

    /**
     * Returns true if the given block identifier is a safe, placeable palette block
     * (excludes fluids, fire, operator/technical blocks, wall/potted variants, and non-item blocks except dirt_path).
     */
    public static boolean isAllowedPaletteBlock(Identifier id) {
        if (id == null) {
            return false;
        }
        String path = id.getPath();
        if (EXCLUDED_BLOCK_PATHS.contains(path)) return false;
        if (path.endsWith("_wall_sign") || path.endsWith("_wall_hanging_sign")
                || path.endsWith("_wall_fan") || path.endsWith("_wall_torch")
                || path.endsWith("_wall_head") || path.endsWith("_wall_skull")
                || path.endsWith("_wall_banner") || path.endsWith("_cake")) {
            return false;
        }
        if (path.startsWith("potted_") || path.startsWith("attached_") || path.startsWith("infested_")) {
            return false;
        }
        try {
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                return false;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block == Blocks.DIRT_PATH) {
                return true;
            }
            var defaultState = block.defaultBlockState();
            if (defaultState.isAir() || !defaultState.getFluidState().isEmpty()) {
                return false;
            }
            Item item = block.asItem();
            return item != null && item != Items.AIR;
        } catch (Exception e) {
            return false;
        }
    }

    public static List<Identifier> getAllAvailableBlocks() {
        try {
            return BuiltInRegistries.BLOCK.keySet().stream()
                    .filter(BlockPickerHelper::isAllowedPaletteBlock)
                    .sorted(Comparator.comparing(Identifier::toString))
                    .toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    public static List<Identifier> filterBlocks(List<Identifier> blocks, String query) {
        if (blocks == null) return List.of();
        if (query == null || query.isBlank()) return blocks;
        String q = query.toLowerCase().trim();
        return blocks.stream()
                .filter(id -> id.getPath().toLowerCase().contains(q)
                        || id.getNamespace().toLowerCase().contains(q)
                        || id.toString().toLowerCase().contains(q))
                .toList();
    }

    public static int getTotalPages(int itemCount, int pageSize) {
        if (itemCount <= 0 || pageSize <= 0) return 1;
        return (int) Math.ceil((double) itemCount / pageSize);
    }

    public static List<Identifier> getPageItems(List<Identifier> items, int page, int pageSize) {
        if (items == null || items.isEmpty() || pageSize <= 0) return List.of();
        int totalPages = getTotalPages(items.size(), pageSize);
        int clampedPage = Math.clamp(page, 0, totalPages - 1);
        int fromIndex = clampedPage * pageSize;
        int toIndex = Math.min(fromIndex + pageSize, items.size());
        if (fromIndex >= items.size()) return List.of();
        return items.subList(fromIndex, toIndex);
    }

    public static String formatDisplayName(Identifier id) {
        if (id == null) return "";
        String[] parts = id.getPath().split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return sb.toString();
    }

    public static String formatShortName(String path) {
        if (path == null) return "";
        String name = path.replace('_', ' ');
        return name.length() > 6 ? name.substring(0, 5) + "." : name;
    }
}
