package com.pavelet.server.interaction;

import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * Formats detailed multi-line and Action Bar error feedback messages for players on the server.
 */
public final class ServerFeedbackFormatter {

    private ServerFeedbackFormatter() {
        // Utility class
    }

    public static String formatItemName(Item item) {
        if (item == null) return "Unknown";
        String name = new ItemStack(item).getHoverName().getString();
        if (name.isBlank() || name.startsWith("block.") || name.startsWith("item.")) {
            var key = BuiltInRegistries.ITEM.getKey(item);
            if (key != null) {
                String[] parts = key.getPath().split("_");
                StringBuilder sb = new StringBuilder();
                for (String part : parts) {
                    if (!part.isEmpty()) {
                        if (!sb.isEmpty()) sb.append(" ");
                        sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
                    }
                }
                return sb.toString();
            }
        }
        return name;
    }

    public static Component createMaterialErrorChat(Map<Item, InventoryValidator.MaterialRequirement> reqs) {
        MutableComponent root = Component.literal("§c[Pavelet] Cannot build path! Missing materials:\n");
        for (var req : reqs.values()) {
            if (!req.isSufficient()) {
                String itemName = formatItemName(req.item());
                root.append(Component.literal("  §7- §e" + itemName + ": §c" + req.missingCount()
                        + " missing §7(Have: " + req.availableCount() + "/" + req.requiredCount() + ")\n"));
            }
        }

        Component statusBtn = Component.literal("§b[📋 View Status]")
                .withStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent.RunCommand("/pvl status"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to run §f/pvl status"))));

        Component clearBtn = Component.literal("§c[✖ Clear Waypoints]")
                .withStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent.RunCommand("/pvl clear"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to run §f/pvl clear"))));

        root.append(Component.literal("  ")).append(statusBtn).append(Component.literal(" ")).append(clearBtn);
        return root;
    }

    public static Component createPathStartNotification(int waypointCount) {
        MutableComponent root = Component.literal("§7[§6Pavelet§7] §aConstructing path across " + waypointCount + " waypoints... ");
        Component cancelBtn = Component.literal("§c[✖ Cancel Build]")
                .withStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent.RunCommand("/pvl cancel"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to run §f/pvl cancel"))));
        root.append(cancelBtn);
        return root;
    }

    public static Component createPreviousTaskWarningChat() {
        MutableComponent root = Component.literal("§7[§6Pavelet§7] §eA previous path construction is still in progress!\n")
                .append(Component.literal("§7  Confirm again within 5 seconds to cancel the previous path and begin the new path. "));

        Component confirmBtn = Component.literal("§c[✔ Cancel & Start]")
                .withStyle(Style.EMPTY
                        .withClickEvent(new ClickEvent.RunCommand("/pvl confirm"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("§7Click to confirm override"))));

        root.append(confirmBtn);
        return root;
    }

    public static Component createPreviousTaskCancelledNotification() {
        return createPreviousTaskCancelledNotification(true);
    }

    public static Component createPreviousTaskCancelledNotification(boolean refundedMaterials) {
        if (refundedMaterials) {
            return Component.literal("§7[§6Pavelet§7] §ePrevious path construction was cancelled and remaining materials were refunded.");
        }
        return Component.literal("§7[§6Pavelet§7] §ePrevious path construction was cancelled.");
    }

    public static void sendMaterialError(ServerPlayer player, Map<Item, InventoryValidator.MaterialRequirement> reqs) {
        StringBuilder barSb = new StringBuilder("§c[Pavelet] Missing: ");
        int count = 0;
        for (var req : reqs.values()) {
            if (!req.isSufficient()) {
                String itemName = formatItemName(req.item());
                if (count > 0) barSb.append(", ");
                if (count < 3) barSb.append(itemName).append(" x").append(req.missingCount());
                count++;
            }
        }
        if (count > 3) barSb.append(String.format(" (+%d more)", count - 3));
        player.sendSystemMessage(Component.literal(barSb.toString()), true);
        player.sendSystemMessage(createMaterialErrorChat(reqs), false);
    }

    public static void sendDurabilityError(ServerPlayer player, Map<String, ToolRequirementResolver.ToolDurabilitySummary> summaries) {
        StringBuilder chatSb = new StringBuilder("§c[Pavelet] Insufficient tool durability!\n");
        StringBuilder barSb = new StringBuilder("§c[Pavelet] Need: ");
        int count = 0;
        for (var summary : summaries.values()) {
            if (!summary.isSufficient()) {
                String typeName = summary.toolType().substring(0, 1).toUpperCase() + summary.toolType().substring(1);
                if (count > 0) barSb.append(", ");
                barSb.append(typeName).append(" ").append(summary.deficit()).append(" dur");
                chatSb.append("  §7- §e").append(typeName).append(": §c").append(summary.deficit())
                        .append(" durability missing §7(Have: ").append(summary.durabilityAvailable())
                        .append("/").append(summary.durabilityNeeded()).append(")\n");
                count++;
            }
        }
        player.sendSystemMessage(Component.literal(barSb.toString()), true);
        player.sendSystemMessage(Component.literal(chatSb.toString().trim()), false);
    }
}
