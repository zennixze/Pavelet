package com.pavelet.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Shared builder for ChatFormatting-styled messages using translatableWithFallback,
 * ensuring localized display on Pavelet clients and readable English fallbacks on vanilla clients.
 */
public final class PaveletMessages {

    private PaveletMessages() {}

    public static MutableComponent prefix() {
        return Component.literal("[").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("Pavelet").withStyle(ChatFormatting.GOLD))
                .append(Component.literal("] ").withStyle(ChatFormatting.GRAY));
    }

    public static MutableComponent blueprintPrefix() {
        return Component.literal("[").withStyle(ChatFormatting.GRAY)
                .append(Component.literal("Pavelet Blueprint").withStyle(ChatFormatting.GOLD))
                .append(Component.literal("] ").withStyle(ChatFormatting.GRAY));
    }

    public static MutableComponent body(String key, String fallback, ChatFormatting color, Object... args) {
        MutableComponent comp = Component.translatableWithFallback(key, fallback, args);
        return color != null ? comp.withStyle(color) : comp;
    }

    public static MutableComponent prefixed(String key, String fallback, ChatFormatting color, Object... args) {
        return prefix().append(body(key, fallback, color, args));
    }

    public static MutableComponent error(String key, String fallback, Object... args) {
        return Component.literal("[Pavelet] ").withStyle(ChatFormatting.RED)
                .append(body(key, fallback, ChatFormatting.RED, args));
    }

    public static MutableComponent errorLiteral(String message) {
        return Component.literal("[Pavelet] " + (message != null ? message : "")).withStyle(ChatFormatting.RED);
    }

    public static MutableComponent warn(String key, String fallback, Object... args) {
        return prefix().append(body(key, fallback, ChatFormatting.YELLOW, args));
    }

    public static MutableComponent success(String key, String fallback, Object... args) {
        return prefix().append(body(key, fallback, ChatFormatting.GREEN, args));
    }

    public static MutableComponent blueprint(String key, String fallback, ChatFormatting color, Object... args) {
        return blueprintPrefix().append(body(key, fallback, color, args));
    }

    public static MutableComponent blueprintError(String key, String fallback, Object... args) {
        return Component.literal("[Pavelet Blueprint] ").withStyle(ChatFormatting.RED)
                .append(body(key, fallback, ChatFormatting.RED, args));
    }

    public static MutableComponent blueprintWarn(String key, String fallback, Object... args) {
        return Component.literal("[Pavelet Blueprint] ").withStyle(ChatFormatting.YELLOW)
                .append(body(key, fallback, ChatFormatting.YELLOW, args));
    }

    public static MutableComponent styled(String text, ChatFormatting color) {
        return Component.literal(text != null ? text : "").withStyle(color);
    }

    public static Component buildHelpMessage(String menuKeyLabel, boolean isBlueprintMode, boolean showMenuButton) {
        String keyHint = (menuKeyLabel != null && !menuKeyLabel.isBlank()) ? menuKeyLabel : "/pvl menu";
        MutableComponent root = body("pavelet.help.header", "=== Pavelet Quick Guide ===", ChatFormatting.GOLD)
                .append("\n");
        root.append(body("pavelet.help.controls_label", "Controls: ", ChatFormatting.YELLOW))
                .append(body(
                        "pavelet.help.controls",
                        "%s Toggle | %s Add Point | %s Build/Lock | %s Undo",
                        ChatFormatting.GRAY,
                        body("pavelet.input.shift_lmb", "Shift+LMB", ChatFormatting.WHITE),
                        body("pavelet.input.rmb", "RMB", ChatFormatting.WHITE),
                        body("pavelet.input.shift_rmb", "Shift+RMB", ChatFormatting.WHITE),
                        body("pavelet.input.shift_rmb_air", "Shift+RMB (Air)", ChatFormatting.WHITE)))
                .append("\n");
        root.append(body("pavelet.help.scroll_label", "Quick Adjust: ", ChatFormatting.YELLOW))
                .append(body(
                        "pavelet.help.scroll",
                        "%s Preset | %s Width (1-5) | %s Open Menu",
                        ChatFormatting.GRAY,
                        styled("Shift+Scroll", ChatFormatting.WHITE),
                        styled("R+Scroll", ChatFormatting.WHITE),
                        styled("[" + keyHint + "]", ChatFormatting.WHITE)))
                .append("\n");
        if (isBlueprintMode) {
            root.append(body(
                            "pavelet.help.commands_blueprint",
                            "Blueprint Commands: %s",
                            ChatFormatting.YELLOW,
                            styled("/pvl toggle|preset|radius|tool|undo|redo|clear|status|menu", ChatFormatting.WHITE)))
                    .append("\n");
        } else {
            root.append(body(
                            "pavelet.help.commands",
                            "Commands: %s",
                            ChatFormatting.YELLOW,
                            styled("/pvl toggle|preset|radius|tool|confirm|cancel|undo|redo|clear|status|menu", ChatFormatting.WHITE)))
                    .append("\n");
        }
        if (showMenuButton) {
            Component openMenuBtn = Component.translatableWithFallback("pavelet.help.open_menu_btn", "[⚙ Open Menu]")
                    .withStyle(Style.EMPTY
                            .withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent.RunCommand("/pvl menu"))
                            .withHoverEvent(new HoverEvent.ShowText(
                                    Component.translatableWithFallback(
                                            "pavelet.help.open_menu_hover",
                                            "Click to open Pavelet Configuration & Presets")
                                            .withStyle(ChatFormatting.GRAY))));
            root.append(Component.literal("  ")).append(openMenuBtn);
        } else {
            root.append(body(
                    "pavelet.help.vanilla_client_note",
                    "Tip: Install the Pavelet client mod for live 3D previews, scroll controls, and the in-game menu.",
                    ChatFormatting.GRAY));
        }
        return root;
    }
}
