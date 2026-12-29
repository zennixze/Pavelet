package com.pavelet.client.gui;

import com.pavelet.client.hud.MaterialCostEstimator;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.util.PaveletMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Helper that renders the Survival Material Checklist tab inside {@link PaveletPresetScreen}.
 * Uses pixel-aligned multi-column StringWidgets and a native card layout.
 */
public final class PaveletMaterialTabHelper {

    private PaveletMaterialTabHelper() {
        // Utility class
    }

    public static void initMaterialsTab(
            Minecraft client,
            PathPreset activePreset,
            Font font,
            int width,
            int height,
            Consumer<AbstractWidget> widgetAdder
    ) {
        if (client == null || client.player == null || client.level == null) {
            Component header = Component.translatableWithFallback(
                    "pavelet.gui.materials.out_of_world.title",
                    "Material Checklist is available only in-game.").withStyle(ChatFormatting.YELLOW);
            Component subheader = Component.translatableWithFallback(
                    "pavelet.gui.materials.out_of_world.subtitle",
                    "Join a world to view live waypoint routes and inventory status.").withStyle(ChatFormatting.GRAY);

            int hw = font.width(header);
            int sw = font.width(subheader);
            int centerY = height / 2 - 16;

            widgetAdder.accept(new StringWidget(width / 2 - hw / 2, centerY, hw, 14, header, font));
            widgetAdder.accept(new StringWidget(width / 2 - sw / 2, centerY + 16, sw, 14, subheader, font));
            return;
        }

        if (activePreset == null) {
            return;
        }

        Player player = client.player;
        boolean isCreative = player.isCreative() || player.getAbilities().instabuild;

        int tableW = Math.min(410, width - 20);
        int tableLeft = (width - tableW) / 2;
        int topY = 46;

        // Header Preset Title
        String displayPresetName = PaveletHudOverlay.resolvePresetDisplayName(activePreset, activePreset.id());
        Component titleComp = PaveletMessages.styled("[Preset] ", ChatFormatting.GOLD)
                .append(PaveletMessages.styled(displayPresetName, ChatFormatting.WHITE))
                .append(PaveletMessages.styled(" (ID: " + activePreset.id().getPath() + ")", ChatFormatting.GRAY));
        widgetAdder.accept(new StringWidget(tableLeft, topY, tableW, 12, titleComp, font));
        topY += 15;

        if (isCreative) {
            widgetAdder.accept(new StringWidget(
                    tableLeft, topY, tableW, 14,
                    Component.translatableWithFallback(
                            "pavelet.gui.materials.creative_mode",
                            "Creative Mode Active: Unlimited placements, 0 items consumed.").withStyle(ChatFormatting.AQUA), font
            ));
            return;
        }

        // Determine if we are inspecting an active waypoint session or preset template
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        Map<Item, Integer> requiredMap = new LinkedHashMap<>();
        int sampleDirtPathBlocks = 0;

        MaterialCostEstimator.CostSummary activeSummary = null;
        if (session.size() >= 2) {
            PlayerPaveletData data = ClientInteractionHandler.getPlayerData(player);
            int radius = data.radiusOverride() > 0 ? data.radiusOverride() : activePreset.defaultRadius();
            activeSummary = MaterialCostEstimator.estimateWaypointCost(
                    client.level,
                    player.getInventory(),
                    session.getWaypoints(),
                    radius,
                    activePreset,
                    false
            );
            requiredMap.putAll(activeSummary.required());

            Component sufficiencyComp = activeSummary.isSufficient()
                    ? Component.translatableWithFallback("pavelet.gui.materials.ready_100", "100% (Ready)").withStyle(ChatFormatting.GREEN)
                    : PaveletMessages.styled(String.format(Locale.ROOT, "%.0f%%", activeSummary.sufficientRatio() * 100), ChatFormatting.RED);
            Component routeBanner = Component.translatableWithFallback(
                    "pavelet.gui.materials.active_route",
                    "Active Route: %s blocks | Route Sufficiency: %s",
                    PaveletMessages.styled(MaterialCostEstimator.formatStackNotation(activeSummary.totalBlocks()), ChatFormatting.WHITE),
                    sufficiencyComp).withStyle(ChatFormatting.YELLOW);
            widgetAdder.accept(new StringWidget(tableLeft, topY, tableW, 12, routeBanner, font));
        } else {
            // Preset template breakdown (estimate 64 blocks reference road)
            int sampleTotal = 64;
            double totalWeight = activePreset.palette().stream().mapToDouble(PaletteEntry::weight).sum();
            Identifier dirtPathId = BuiltInRegistries.BLOCK.getKey(Blocks.DIRT_PATH);
            for (PaletteEntry entry : activePreset.palette()) {
                int count = Math.max(1, (int) Math.round((entry.weight() / Math.max(1.0, totalWeight)) * sampleTotal));
                if (entry.blockId() != null && entry.blockId().equals(dirtPathId)) {
                    sampleDirtPathBlocks += count;
                    continue;
                }
                Item item = resolveItem(entry.blockId());
                if (item != Items.AIR) {
                    requiredMap.merge(item, count, Integer::sum);
                }
            }
            widgetAdder.accept(new StringWidget(
                    tableLeft, topY, tableW, 12,
                    Component.translatableWithFallback(
                            "pavelet.gui.materials.sample_header",
                            "No active waypoints marked. Showing estimated 64-block sample breakdown.").withStyle(ChatFormatting.GRAY), font
            ));
        }

        topY = 76; // Start of Table Box

        // Column X coordinates and widths
        int col1X = tableLeft + 8;
        int col1W = 145; // Material Name
        int col2X = tableLeft + 158;
        int col2W = 55;  // Need
        int col3X = tableLeft + 218;
        int col3W = 60;  // Inventory
        int col4X = tableLeft + 283;
        int col4W = 55;  // Deficit
        int col5X = tableLeft + 343;
        int col5W = 60;  // Status

        // Table Header Row
        widgetAdder.accept(new StringWidget(col1X, topY + 3, col1W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.material", "Material").withStyle(ChatFormatting.GOLD), font));
        widgetAdder.accept(new StringWidget(col2X, topY + 3, col2W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.need", "Need").withStyle(ChatFormatting.YELLOW), font));
        widgetAdder.accept(new StringWidget(col3X, topY + 3, col3W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.inventory", "Inventory").withStyle(ChatFormatting.AQUA), font));
        widgetAdder.accept(new StringWidget(col4X, topY + 3, col4W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.deficit", "Deficit").withStyle(ChatFormatting.RED), font));
        widgetAdder.accept(new StringWidget(col5X, topY + 3, col5W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.status", "Status").withStyle(ChatFormatting.WHITE), font));

        int tableBottom = height - 32;
        int rowY = topY + 18;
        int toolCount = (activeSummary != null && activeSummary.toolCosts() != null)
                ? activeSummary.toolCosts().size() : 0;
        int reservedBottomPx = 0;
        if (toolCount > 0) {
            reservedBottomPx += 34 + (toolCount * 14);
        }
        if (sampleDirtPathBlocks > 0) {
            reservedBottomPx += 16;
        }
        int availableForItems = Math.max(16, (tableBottom - rowY) - reservedBottomPx);
        int maxRows = Math.max(1, availableForItems / 16);
        boolean willTruncate = requiredMap.size() > maxRows;
        int displayLimit = willTruncate ? Math.max(1, maxRows - 1) : maxRows;
        int rowIndex = 0;

        if (requiredMap.isEmpty()) {
            Component emptyMsg = sampleDirtPathBlocks > 0
                    ? Component.translatableWithFallback(
                            "pavelet.gui.materials.dirt_path_only",
                            "Dirt Path (~%s blocks): Shovel on soil, or Dirt on stone/sand",
                            sampleDirtPathBlocks).withStyle(ChatFormatting.GREEN)
                    : Component.translatableWithFallback(
                            "pavelet.gui.materials.no_items_needed",
                            "No inventory items required! (Direct shovel conversion on soil)").withStyle(ChatFormatting.GREEN);
            widgetAdder.accept(new StringWidget(
                    tableLeft + 8, rowY + 4, tableW - 16, 14,
                    emptyMsg, font
            ));
            rowY += 22;
            sampleDirtPathBlocks = 0;
        } else {
            for (Map.Entry<Item, Integer> entry : requiredMap.entrySet()) {
                if (rowIndex++ >= displayLimit) {
                    widgetAdder.accept(new StringWidget(
                            tableLeft + 8, rowY, tableW - 16, 12,
                            Component.translatableWithFallback(
                                    "pavelet.gui.materials.more_materials",
                                    "... and %s more materials",
                                    requiredMap.size() - displayLimit).withStyle(ChatFormatting.GRAY), font
                    ));
                    rowY += 16;
                    break;
                }

                Item item = entry.getKey();
                int required = entry.getValue();
                int available = player != null ? InventoryValidator.countItem(player.getInventory(), item) : 0;
                int missing = Math.max(0, required - available);
                boolean isReady = missing == 0;

                String itemName = resolveDisplayName(item);
                if (font.width(itemName) > col1W - 4) {
                    while (itemName.length() > 4 && font.width(itemName + "..") > col1W - 4) {
                        itemName = itemName.substring(0, itemName.length() - 1);
                    }
                    itemName = itemName + "..";
                }

                widgetAdder.accept(new StringWidget(col1X, rowY, col1W, 12, PaveletMessages.styled(itemName, ChatFormatting.WHITE), font));
                widgetAdder.accept(new StringWidget(col2X, rowY, col2W, 12, PaveletMessages.styled(MaterialCostEstimator.formatShortStack(required), ChatFormatting.YELLOW), font));
                widgetAdder.accept(new StringWidget(col3X, rowY, col3W, 12, PaveletMessages.styled(MaterialCostEstimator.formatShortStack(available), ChatFormatting.AQUA), font));
                widgetAdder.accept(new StringWidget(col4X, rowY, col4W, 12, missing > 0
                        ? PaveletMessages.styled(MaterialCostEstimator.formatShortStack(missing), ChatFormatting.RED)
                        : PaveletMessages.styled("0", ChatFormatting.GRAY), font));
                widgetAdder.accept(new StringWidget(col5X, rowY, col5W, 12,
                        isReady
                                ? Component.translatableWithFallback("pavelet.gui.materials.status.ready", "✔ Ready").withStyle(ChatFormatting.GREEN)
                                : Component.translatableWithFallback("pavelet.gui.materials.status.missing", "✖ Missing").withStyle(ChatFormatting.RED), font));

                rowY += 16;
            }
            if (sampleDirtPathBlocks > 0 && rowY + 14 <= tableBottom) {
                widgetAdder.accept(new StringWidget(
                        tableLeft + 8, rowY, tableW - 16, 12,
                        Component.translatableWithFallback(
                                "pavelet.gui.materials.dirt_path_extra",
                                "+ ~%s Dirt Path (Shovel on soil, or Dirt on stone/sand)",
                                sampleDirtPathBlocks).withStyle(ChatFormatting.GRAY), font
                ));
                rowY += 15;
            }
        }

        // Tool Durability Section (bounded strictly inside tableBottom)
        if (activeSummary != null && !activeSummary.toolCosts().isEmpty() && rowY + 32 <= tableBottom) {
            rowY += 4;
            widgetAdder.accept(new StringWidget(
                    tableLeft + 8, rowY, tableW - 16, 12,
                    Component.translatableWithFallback("pavelet.gui.materials.tools.header", "──── 🔨 Tool Durability Requirements ────").withStyle(ChatFormatting.GOLD), font));
            rowY += 14;

            widgetAdder.accept(new StringWidget(col1X, rowY, col1W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.tool_type", "Tool Type").withStyle(ChatFormatting.GOLD), font));
            widgetAdder.accept(new StringWidget(col2X, rowY, col2W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.need", "Need").withStyle(ChatFormatting.YELLOW), font));
            widgetAdder.accept(new StringWidget(col3X, rowY, col3W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.available", "Available").withStyle(ChatFormatting.AQUA), font));
            widgetAdder.accept(new StringWidget(col4X, rowY, col4W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.deficit", "Deficit").withStyle(ChatFormatting.RED), font));
            widgetAdder.accept(new StringWidget(col5X, rowY, col5W, 12, Component.translatableWithFallback("pavelet.gui.materials.col.status", "Status").withStyle(ChatFormatting.WHITE), font));
            rowY += 14;

            for (var toolEntry : activeSummary.toolCosts().values()) {
                if (rowY + 12 > tableBottom) {
                    break;
                }
                Component typeComp = formatLocalizedToolType(toolEntry.toolType());
                String availableStr = toolEntry.durabilityAvailable()
                        + " (" + toolEntry.toolCount() + "×)";
                boolean isReady = toolEntry.isSufficient();

                widgetAdder.accept(new StringWidget(col1X, rowY, col1W, 12, typeComp.copy().withStyle(ChatFormatting.WHITE), font));
                widgetAdder.accept(new StringWidget(col2X, rowY, col2W, 12, PaveletMessages.styled(String.valueOf(toolEntry.durabilityNeeded()), ChatFormatting.YELLOW), font));
                widgetAdder.accept(new StringWidget(col3X, rowY, col3W, 12, PaveletMessages.styled(availableStr, ChatFormatting.AQUA), font));
                widgetAdder.accept(new StringWidget(col4X, rowY, col4W, 12, toolEntry.deficit() > 0
                        ? PaveletMessages.styled(String.valueOf(toolEntry.deficit()), ChatFormatting.RED)
                        : PaveletMessages.styled("0", ChatFormatting.GRAY), font));
                widgetAdder.accept(new StringWidget(col5X, rowY, col5W, 12,
                        isReady
                                ? Component.translatableWithFallback("pavelet.gui.materials.status.ready", "✔ Ready").withStyle(ChatFormatting.GREEN)
                                : Component.translatableWithFallback("pavelet.gui.materials.status.missing", "✖ Missing").withStyle(ChatFormatting.RED), font));

                rowY += 14;
            }
        }
    }

    private static Component formatLocalizedToolType(String toolType) {
        if (toolType == null || toolType.isBlank()) {
            return Component.translatableWithFallback("pavelet.gui.materials.tool.generic", "Tool");
        }
        String lower = toolType.toLowerCase(Locale.ROOT);
        String fallback = toolType.substring(0, 1).toUpperCase(Locale.ROOT) + toolType.substring(1);
        return Component.translatableWithFallback("pavelet.gui.materials.tool." + lower, fallback);
    }

    private static Item resolveItem(Identifier blockId) {
        if (blockId == null || !BuiltInRegistries.BLOCK.containsKey(blockId)) {
            return Items.AIR;
        }
        var block = BuiltInRegistries.BLOCK.getValue(blockId);
        Item item = block.asItem();
        return item != null ? item : Items.AIR;
    }

    private static String resolveDisplayName(Item item) {
        if (item == null || item == Items.AIR) {
            return "Soil / Dirt";
        }
        ItemStack stack = new ItemStack(item);
        String name = stack.getHoverName().getString();
        if (name != null && !name.isBlank()) {
            return name;
        }
        return item.toString();
    }
}
