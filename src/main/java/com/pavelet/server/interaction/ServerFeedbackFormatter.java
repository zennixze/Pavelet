package com.pavelet.server.interaction;

import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.util.PaveletMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.Map;

/**
 * Formats detailed multi-line and Action Bar feedback messages for players on the server.
 */
public final class ServerFeedbackFormatter {

    private ServerFeedbackFormatter() {}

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
        MutableComponent root = PaveletMessages.error(
                "pavelet.feedback.missing_materials_header",
                "Cannot build path! Missing materials:").append("\n");
        for (var req : reqs.values()) {
            if (!req.isSufficient()) {
                String itemName = formatItemName(req.item());
                MutableComponent line = Component.literal("  - ").withStyle(ChatFormatting.GRAY)
                        .append(PaveletMessages.body(
                                "pavelet.feedback.missing_material_line",
                                "%s: %s missing (%s/%s)",
                                ChatFormatting.GRAY,
                                PaveletMessages.styled(itemName, ChatFormatting.YELLOW),
                                PaveletMessages.styled(String.valueOf(req.missingCount()), ChatFormatting.RED),
                                req.availableCount(),
                                req.requiredCount()))
                        .append("\n");
                root.append(line);
            }
        }

        Component statusBtn = Component.translatableWithFallback("pavelet.feedback.btn_status", "[📋 View Status]")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.RunCommand("/pvl status"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatableWithFallback("pavelet.feedback.btn_status_hover", "Click to run %s",
                                        PaveletMessages.styled("/pvl status", ChatFormatting.WHITE))
                                        .withStyle(ChatFormatting.GRAY))));

        Component clearBtn = Component.translatableWithFallback("pavelet.feedback.btn_clear", "[✖ Clear Waypoints]")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent.RunCommand("/pvl clear"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatableWithFallback("pavelet.feedback.btn_clear_hover", "Click to run %s",
                                        PaveletMessages.styled("/pvl clear", ChatFormatting.WHITE))
                                        .withStyle(ChatFormatting.GRAY))));

        root.append(Component.literal("  ")).append(statusBtn).append(Component.literal(" ")).append(clearBtn);
        return root;
    }

    public static Component createPathStartNotification(int waypointCount) {
        MutableComponent root = PaveletMessages.success(
                "pavelet.feedback.constructing_path",
                "Constructing path across %s waypoints... ",
                waypointCount);
        Component cancelBtn = Component.translatableWithFallback("pavelet.feedback.btn_cancel", "[✖ Cancel Build]")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent.RunCommand("/pvl cancel"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatableWithFallback("pavelet.feedback.btn_cancel_hover", "Click to run %s",
                                        PaveletMessages.styled("/pvl cancel", ChatFormatting.WHITE))
                                        .withStyle(ChatFormatting.GRAY))));
        root.append(cancelBtn);
        return root;
    }

    public static Component createPreviousTaskWarningChat() {
        MutableComponent root = PaveletMessages.warn(
                        "pavelet.feedback.previous_task_warning_line1",
                        "A previous path construction is still in progress!")
                .append("\n")
                .append(Component.literal("  "))
                .append(PaveletMessages.body(
                        "pavelet.feedback.previous_task_warning_line2",
                        "Confirm again within 5 seconds to cancel the previous path and begin the new path. ",
                        ChatFormatting.GRAY));

        Component confirmBtn = Component.translatableWithFallback("pavelet.feedback.btn_override", "[✔ Cancel & Start]")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent.RunCommand("/pvl confirm"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatableWithFallback("pavelet.feedback.btn_override_hover", "Click to confirm override")
                                        .withStyle(ChatFormatting.GRAY))));

        root.append(confirmBtn);
        return root;
    }

    public static Component createPreviousTaskCancelledNotification() {
        return createPreviousTaskCancelledNotification(true);
    }

    public static Component createPreviousTaskCancelledNotification(boolean refundedMaterials) {
        if (refundedMaterials) {
            return PaveletMessages.warn(
                    "pavelet.hud.previous_task_cancelled",
                    "Previous path construction was cancelled and remaining materials were refunded.");
        }
        return PaveletMessages.warn(
                "pavelet.hud.previous_task_cancelled_no_refund",
                "Previous path construction was cancelled.");
    }

    public static void sendMaterialError(ServerPlayer player, Map<Item, InventoryValidator.MaterialRequirement> reqs) {
        MutableComponent bar = PaveletMessages.error("pavelet.feedback.missing_short_prefix", "Missing: ");
        int count = 0;
        for (var req : reqs.values()) {
            if (!req.isSufficient()) {
                if (count > 0 && count < 3) {
                    bar.append(Component.literal(", ").withStyle(ChatFormatting.RED));
                }
                if (count < 3) {
                    bar.append(PaveletMessages.styled(formatItemName(req.item()) + " x" + req.missingCount(), ChatFormatting.RED));
                }
                count++;
            }
        }
        if (count > 3) {
            bar.append(PaveletMessages.body("pavelet.feedback.more_count", " (+%s more)", ChatFormatting.RED, count - 3));
        }
        player.sendSystemMessage(bar, true);
        player.sendSystemMessage(createMaterialErrorChat(reqs), false);
    }

    public static Component formatLocalizedToolType(String toolType) {
        if (toolType == null || toolType.isBlank()) {
            return Component.translatableWithFallback("pavelet.gui.materials.tool.generic", "Tool");
        }
        String lower = toolType.toLowerCase(Locale.ROOT);
        String fallback = toolType.substring(0, 1).toUpperCase(Locale.ROOT) + toolType.substring(1);
        return Component.translatableWithFallback("pavelet.gui.materials.tool." + lower, fallback);
    }

    public static void sendDurabilityError(ServerPlayer player, Map<String, ToolRequirementResolver.ToolDurabilitySummary> summaries) {
        MutableComponent chat = PaveletMessages.error(
                "pavelet.feedback.insufficient_durability_header",
                "Insufficient tool durability!");
        MutableComponent bar = PaveletMessages.error("pavelet.feedback.need_short_prefix", "Need: ");
        int count = 0;
        for (var summary : summaries.values()) {
            if (!summary.isSufficient()) {
                Component typeComp = formatLocalizedToolType(summary.toolType());
                if (count > 0) {
                    bar.append(Component.literal(", ").withStyle(ChatFormatting.RED));
                }
                bar.append(typeComp.copy().withStyle(ChatFormatting.RED))
                        .append(PaveletMessages.styled(" " + summary.deficit() + " dur", ChatFormatting.RED));
                chat.append("\n")
                        .append(Component.literal("  - ").withStyle(ChatFormatting.GRAY))
                        .append(PaveletMessages.body(
                                "pavelet.feedback.missing_durability_line",
                                "%s: %s durability missing (%s/%s)",
                                ChatFormatting.GRAY,
                                typeComp.copy().withStyle(ChatFormatting.YELLOW),
                                PaveletMessages.styled(String.valueOf(summary.deficit()), ChatFormatting.RED),
                                summary.durabilityAvailable(),
                                summary.durabilityNeeded()));
                count++;
            }
        }
        player.sendSystemMessage(bar, true);
        player.sendSystemMessage(chat, false);
    }
}
