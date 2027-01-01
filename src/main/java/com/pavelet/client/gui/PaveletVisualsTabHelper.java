package com.pavelet.client.gui;

import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/**
 * Initializes the Visuals & HUD tab controls for {@link PaveletPresetScreen}.
 */
public final class PaveletVisualsTabHelper {

    private static final int OPACITY_MIN_PCT = 20;
    private static final int OPACITY_MAX_PCT = 85;
    private static final int OPACITY_STEP_PCT = 5;
    private static final int OPACITY_STEPS = (OPACITY_MAX_PCT - OPACITY_MIN_PCT) / OPACITY_STEP_PCT;

    private PaveletVisualsTabHelper() {}

    public static void initVisualsTab(PaveletPresetScreen screen) {
        int totalW = Math.min(340, screen.width - 32);
        int colSpacing = 8;
        int colW = (totalW - colSpacing) / 2;
        int col1X = screen.width / 2 - totalW / 2;
        int col2X = col1X + colW + colSpacing;
        int y = 44;

        Component subTitle = Component.translatableWithFallback(
                "pavelet.gui.visuals.subtitle",
                "Client Preferences (Active in All Modes)"
        ).withStyle(ChatFormatting.DARK_AQUA);
        screen.addRenderable(new StringWidget(col1X, y, totalW, 12, subTitle, screen.getFont()));
        y += 14;

        // Row 1: Waypoint Preview (Left) & Boundary Rails (Right)
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.showWaypointPreview").append(": " + (screen.cfgShowWaypointPreview ? "ON" : "OFF")), b -> {
            screen.cfgShowWaypointPreview = !screen.cfgShowWaypointPreview;
            b.setMessage(Component.translatable("pavelet.config.showWaypointPreview").append(": " + (screen.cfgShowWaypointPreview ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.showWaypointPreview.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.showWaypointWidthPreview").append(": " + (screen.cfgShowWaypointWidthPreview ? "ON" : "OFF")), b -> {
            screen.cfgShowWaypointWidthPreview = !screen.cfgShowWaypointWidthPreview;
            b.setMessage(Component.translatable("pavelet.config.showWaypointWidthPreview").append(": " + (screen.cfgShowWaypointWidthPreview ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.showWaypointWidthPreview.desc")))
                .bounds(col2X, y, colW, 18).build());

        // Row 2: Ghost Style (Left) & Ghost Opacity Slider (Right)
        y += 21;
        double initialOpacityFrac = Math.clamp(
                (screen.cfgGhostBlockOpacity - PaveletConfig.MIN_GHOST_OPACITY)
                        / (PaveletConfig.MAX_GHOST_OPACITY - PaveletConfig.MIN_GHOST_OPACITY),
                0.0, 1.0
        );
        AbstractSliderButton opacitySlider = new AbstractSliderButton(
                col2X, y, colW, 18,
                formatOpacityLabel(screen.cfgGhostBlockOpacity),
                initialOpacityFrac
        ) {
            @Override
            protected void updateMessage() {
                this.setMessage(formatOpacityLabel(screen.cfgGhostBlockOpacity));
            }

            @Override
            protected void applyValue() {
                int pct = OPACITY_MIN_PCT + (int) Math.round(this.value * OPACITY_STEPS) * OPACITY_STEP_PCT;
                pct = Math.clamp(pct, OPACITY_MIN_PCT, OPACITY_MAX_PCT);
                screen.cfgGhostBlockOpacity = pct / 100.0f;
            }
        };
        opacitySlider.setTooltip(Tooltip.create(Component.translatable("pavelet.config.ghostBlockOpacity.desc")));
        opacitySlider.active = !PaveletConfig.GHOST_STYLE_WIREFRAME.equals(
                PaveletConfig.normalizeGhostStyle(screen.cfgGhostBlockStyle));

        screen.addRenderableWidgetHelper(Button.builder(
                formatGhostStyleButton(screen.cfgGhostBlockStyle), b -> {
            screen.cfgGhostBlockStyle = PaveletConfig.cycleGhostStyle(screen.cfgGhostBlockStyle);
            b.setMessage(formatGhostStyleButton(screen.cfgGhostBlockStyle));
            opacitySlider.active = !PaveletConfig.GHOST_STYLE_WIREFRAME.equals(screen.cfgGhostBlockStyle);
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.ghostBlockStyle.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(opacitySlider);

        // Row 3: Dynamic Ghost Line (Left) & Co-Op Previews (Right)
        y += 21;
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.showDynamicGhostLine").append(": " + (screen.cfgShowGhostLine ? "ON" : "OFF")), b -> {
            screen.cfgShowGhostLine = !screen.cfgShowGhostLine;
            b.setMessage(Component.translatable("pavelet.config.showDynamicGhostLine").append(": " + (screen.cfgShowGhostLine ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.showDynamicGhostLine.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatableWithFallback("pavelet.config.showCoopPreviews", "Co-Op Previews").append(": " + (screen.cfgShowCoopPreviews ? "ON" : "OFF")), b -> {
            screen.cfgShowCoopPreviews = !screen.cfgShowCoopPreviews;
            b.setMessage(Component.translatableWithFallback("pavelet.config.showCoopPreviews", "Co-Op Previews").append(": " + (screen.cfgShowCoopPreviews ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.config.showCoopPreviews.desc", "Show waypoint lines and previews of nearby team builders in multiplayer.")))
                .bounds(col2X, y, colW, 18).build());

        // Row 4: Contextual HUD (Left) & Action Bar Feedback (Right)
        y += 21;
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatableWithFallback("pavelet.config.showContextualHudShort", "Contextual HUD").append(": " + (screen.cfgShowContextualHud ? "ON" : "OFF")), b -> {
            screen.cfgShowContextualHud = !screen.cfgShowContextualHud;
            b.setMessage(Component.translatableWithFallback("pavelet.config.showContextualHudShort", "Contextual HUD").append(": " + (screen.cfgShowContextualHud ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.showContextualHud.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.showActionBarFeedback").append(": " + (screen.cfgShowActionBar ? "ON" : "OFF")), b -> {
            screen.cfgShowActionBar = !screen.cfgShowActionBar;
            b.setMessage(Component.translatable("pavelet.config.showActionBarFeedback").append(": " + (screen.cfgShowActionBar ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.showActionBarFeedback.desc")))
                .bounds(col2X, y, colW, 18).build());

        // Row 5: Intercept Mouse Scroll (Left) & Invert Scroll Direction (Right)
        y += 21;
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.interceptMouseScroll").append(": " + (screen.cfgInterceptScroll ? "ON" : "OFF")), b -> {
            screen.cfgInterceptScroll = !screen.cfgInterceptScroll;
            b.setMessage(Component.translatable("pavelet.config.interceptMouseScroll").append(": " + (screen.cfgInterceptScroll ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.interceptMouseScroll.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.invertScrollDirection").append(": " + (screen.cfgInvertScroll ? "ON" : "OFF")), b -> {
            screen.cfgInvertScroll = !screen.cfgInvertScroll;
            b.setMessage(Component.translatable("pavelet.config.invertScrollDirection").append(": " + (screen.cfgInvertScroll ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.invertScrollDirection.desc")))
                .bounds(col2X, y, colW, 18).build());

        // Row 6: Smart Hotbar Auto-Pick (Left) & Confirm Before Build (Right)
        y += 21;
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatable("pavelet.config.enableBlueprintAutoPick").append(": " + (screen.cfgEnableAutoPick ? "ON" : "OFF")), b -> {
            screen.cfgEnableAutoPick = !screen.cfgEnableAutoPick;
            b.setMessage(Component.translatable("pavelet.config.enableBlueprintAutoPick").append(": " + (screen.cfgEnableAutoPick ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.enableBlueprintAutoPick.desc")))
                .bounds(col1X, y, colW, 18).build());

        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatableWithFallback("pavelet.config.confirmBeforeBuild", "Confirm Before Build").append(": " + (screen.cfgConfirmBeforeBuild ? "ON" : "OFF")), b -> {
            screen.cfgConfirmBeforeBuild = !screen.cfgConfirmBeforeBuild;
            b.setMessage(Component.translatableWithFallback("pavelet.config.confirmBeforeBuild", "Confirm Before Build").append(": " + (screen.cfgConfirmBeforeBuild ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.config.confirmBeforeBuild.desc",
                        "Require a second Shift+RMB within 3 seconds to start auto-building, preventing accidental builds when aiming for air undo.")))
                .bounds(col2X, y, colW, 18).build());

        // Row 7: Configure Key Binds (Full Width)
        y += 21;
        screen.addRenderableWidgetHelper(Button.builder(
                Component.translatableWithFallback("pavelet.config.configureKeyBinds", "Configure Key Binds..."), b -> {
            if (screen.getMinecraftInstance() != null) {
                ClientCompat.setScreen(screen.getMinecraftInstance(), new KeyBindsScreen(screen, screen.getMinecraftInstance().options));
            }
        }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.config.configureKeyBinds.desc",
                        "Open Minecraft Controls & Key Binds menu to customize all Pavelet shortcut keys.")))
                .bounds(col1X, y, totalW, 18).build());
    }

    private static Component formatGhostStyleButton(String style) {
        String normalized = PaveletConfig.normalizeGhostStyle(style);
        Component styleLabel = switch (normalized) {
            case PaveletConfig.GHOST_STYLE_TINTED -> Component.translatableWithFallback("pavelet.config.ghostBlockStyle.tinted", "Tinted");
            case PaveletConfig.GHOST_STYLE_WIREFRAME -> Component.translatableWithFallback("pavelet.config.ghostBlockStyle.wireframe", "Wireframe");
            default -> Component.translatableWithFallback("pavelet.config.ghostBlockStyle.textured", "Textured");
        };
        return Component.translatable("pavelet.config.ghostBlockStyle")
                .append(": ")
                .append(styleLabel);
    }

    private static Component formatOpacityLabel(float opacity) {
        int pct = Math.clamp(Math.round(opacity * 100.0f), OPACITY_MIN_PCT, OPACITY_MAX_PCT);
        return Component.translatable("pavelet.config.ghostBlockOpacity").append(": " + pct + "%");
    }
}
