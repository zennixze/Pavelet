package com.pavelet.client.gui;

import com.pavelet.client.network.PaveletServerState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Initializes the paginated Gameplay & Server limits tab controls for {@link PaveletPresetScreen}.
 * Exposes all 12 server-governed rules (locked to synced server values on remote servers)
 * alongside editable player tool and default radius preferences.
 */
public final class PaveletGameplayTabHelper {

    private static final int TOTAL_PAGES = 2;

    private PaveletGameplayTabHelper() {}

    /**
     * Pure helper determining whether the client is connected to a remote/dedicated server.
     */
    public static boolean isRemoteServerConnection(boolean hasLevel, boolean isLocalServer) {
        return hasLevel && !isLocalServer;
    }

    /**
     * Returns true when connected to a remote/dedicated server (in-world and not hosting a local integrated server).
     */
    public static boolean isRemoteServerConnection(Minecraft client) {
        return client != null && isRemoteServerConnection(client.level != null, client.isLocalServer());
    }

    /**
     * Returns true when connected to a remote server that does not have Pavelet installed (Blueprint Mode).
     */
    public static boolean isVanillaBlueprintRemote(boolean remoteServer, boolean serverAuthoritative) {
        return remoteServer && !serverAuthoritative;
    }

    /**
     * Returns true when connected to a remote server with Pavelet installed (authoritative synced rules).
     */
    public static boolean isRemoteAuthoritativeRulesLocked(boolean remoteServer, boolean serverAuthoritative) {
        return remoteServer && serverAuthoritative;
    }

    private static Component remoteRuleLockedTooltip() {
        return Component.translatableWithFallback(
                "pavelet.gui.gameplay.remote_locked_tooltip",
                "Managed by the remote server's config/pavelet.json (synced & read-only in multiplayer)."
        );
    }

    private static Component blueprintInactiveTooltip() {
        return Component.translatableWithFallback(
                "pavelet.gui.gameplay.blueprint_inactive_tooltip",
                "Inactive on vanilla servers (Blueprint Mode uses local visual guides without server auto-build)."
        );
    }

    public static void initGameplayTab(PaveletPresetScreen screen) {
        int totalW = Math.min(340, screen.width - 32);
        int colSpacing = 8;
        int colW = (totalW - colSpacing) / 2;
        int col1X = screen.width / 2 - totalW / 2;
        int col2X = col1X + colW + colSpacing;
        int y = 44;

        screen.gameplayPage = Math.clamp(screen.gameplayPage, 0, TOTAL_PAGES - 1);
        boolean remoteServer = isRemoteServerConnection(screen.getMinecraftInstance());
        boolean serverAuthoritative = PaveletServerState.isServerAuthoritative();
        boolean remoteAuthoritative = isRemoteAuthoritativeRulesLocked(remoteServer, serverAuthoritative);
        boolean vanillaBlueprintRemote = isVanillaBlueprintRemote(remoteServer, serverAuthoritative);

        // Header + Page Switcher
        int navAreaW = 72;
        Component subTitle;
        if (remoteAuthoritative) {
            subTitle = Component.translatableWithFallback(
                    "pavelet.gui.gameplay.header.remote",
                    "Remote Server — Synced server rules (read-only)"
            ).withStyle(ChatFormatting.YELLOW);
        } else if (vanillaBlueprintRemote) {
            subTitle = Component.translatableWithFallback(
                    "pavelet.gui.gameplay.header.vanilla_blueprint",
                    "Vanilla Server (Blueprint Mode) — Auto-build rules inactive"
            ).withStyle(ChatFormatting.AQUA);
        } else {
            subTitle = (screen.gameplayPage == 0
                    ? Component.translatableWithFallback("pavelet.gui.gameplay.header.page1", "Server Rules — Core & Limits (1/2)")
                    : Component.translatableWithFallback("pavelet.gui.gameplay.header.page2", "Server Rules — Survival & Safety (2/2)"))
                    .withStyle(ChatFormatting.GOLD);
        }
        screen.addRenderable(new StringWidget(col1X, y + 2, totalW - navAreaW - 4, 12, subTitle, screen.getFont()));

        int navX = col1X + totalW - navAreaW;
        Button prevPageBtn = Button.builder(Component.literal("◀"), b -> {
            if (screen.gameplayPage > 0) {
                screen.gameplayPage--;
                screen.refreshScreen();
            }
        }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.gameplay.prev_page", "Previous Gameplay page")))
                .bounds(navX, y - 1, 20, 16).build();
        prevPageBtn.active = screen.gameplayPage > 0;
        screen.addRenderableWidgetHelper(prevPageBtn);

        screen.addRenderable(new StringWidget(navX + 22, y + 2, 28, 12,
                Component.literal((screen.gameplayPage + 1) + "/" + TOTAL_PAGES), screen.getFont()));

        Button nextPageBtn = Button.builder(Component.literal("▶"), b -> {
            if (screen.gameplayPage < TOTAL_PAGES - 1) {
                screen.gameplayPage++;
                screen.refreshScreen();
            }
        }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.gameplay.next_page", "Next Gameplay page")))
                .bounds(navX + 52, y - 1, 20, 16).build();
        nextPageBtn.active = screen.gameplayPage < TOTAL_PAGES - 1;
        screen.addRenderableWidgetHelper(nextPageBtn);

        y += 20;

        if (screen.gameplayPage == 0) {
            initCoreAndLimitsPage(screen, col1X, col2X, colW, totalW, y, remoteAuthoritative, vanillaBlueprintRemote);
        } else {
            initSurvivalAndSafetyPage(screen, col1X, col2X, colW, totalW, y, remoteAuthoritative, vanillaBlueprintRemote);
        }
    }

    private static void initCoreAndLimitsPage(
            PaveletPresetScreen screen,
            int col1X, int col2X, int colW, int totalW,
            int y, boolean remoteAuthoritative, boolean vanillaBlueprintRemote
    ) {
        boolean lockAutoBuildRule = remoteAuthoritative || vanillaBlueprintRemote;
        Component autoBuildLockTooltip = remoteAuthoritative ? remoteRuleLockedTooltip() : blueprintInactiveTooltip();

        // Row 1: Default Tool Input (Left) & Default Radius Slider (Right) — always editable for player preference
        Component toolLabelComp = Component.translatableWithFallback("pavelet.gui.gameplay.tool_label", "Tool:");
        int toolLabelW = screen.getFont().width(toolLabelComp) + 4;
        screen.addRenderable(new StringWidget(col1X, y + 4, toolLabelW, 12, toolLabelComp, screen.getFont()));
        screen.cfgDefaultToolInput = new EditBox(screen.getFont(), col1X + toolLabelW, y, colW - toolLabelW, 20, Component.translatable("pavelet.config.defaultTool"));
        screen.cfgDefaultToolInput.setValue(screen.cfgDefaultTool);
        screen.cfgDefaultToolInput.setResponder(val -> {
            screen.cfgDefaultTool = val;
            screen.cfgToolEdited = true;
            boolean valid = PaveletScreenSaveHelper.resolveValidBoundTool(val) != null;
            screen.cfgDefaultToolInput.setTextColor(valid ? EditBox.DEFAULT_TEXT_COLOR : 0xFFFF5555);
        });
        screen.cfgDefaultToolInput.setTooltip(Tooltip.create(Component.translatable("pavelet.config.defaultTool.desc")));
        screen.addRenderableWidgetHelper(screen.cfgDefaultToolInput);

        var radSlider = new AbstractSliderButton(col2X, y, colW, 20,
                Component.translatable("pavelet.config.defaultRadius").append(": " + screen.cfgDefaultRadius), (screen.cfgDefaultRadius - 1) / 4.0) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.defaultRadius").append(": " + screen.cfgDefaultRadius));
            }

            @Override
            protected void applyValue() {
                screen.cfgDefaultRadius = 1 + (int) Math.round(this.value * 4.0);
                screen.cfgDefaultRadiusEdited = true;
            }
        };
        radSlider.setTooltip(Tooltip.create(Component.translatable("pavelet.config.defaultRadius.desc")));
        screen.addRenderableWidgetHelper(radSlider);

        // Row 2: Require Materials Toggle (Left) & Tool Durability Toggle (Right)
        y += 24;
        Button requireMaterialsBtn = Button.builder(
                Component.translatable("pavelet.config.requireMaterialsInSurvival").append(": " + (screen.cfgRequireMaterials ? "ON" : "OFF")), b -> {
            screen.cfgRequireMaterials = !screen.cfgRequireMaterials;
            b.setMessage(Component.translatable("pavelet.config.requireMaterialsInSurvival").append(": " + (screen.cfgRequireMaterials ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.requireMaterialsInSurvival.desc")))
                .bounds(col1X, y, colW, 20).build();
        requireMaterialsBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(requireMaterialsBtn);

        Button consumeDurabilityBtn = Button.builder(
                Component.translatable("pavelet.config.consumeToolDurability").append(": " + (screen.cfgConsumeDurability ? "ON" : "OFF")), b -> {
            screen.cfgConsumeDurability = !screen.cfgConsumeDurability;
            b.setMessage(Component.translatable("pavelet.config.consumeToolDurability").append(": " + (screen.cfgConsumeDurability ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.consumeToolDurability.desc")))
                .bounds(col2X, y, colW, 20).build();
        consumeDurabilityBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(consumeDurabilityBtn);

        // Row 3: Generation Speed Slider (Left) & Max Segment Length (Right — locally active on Vanilla Blueprint servers)
        y += 24;
        double speedRatio = Math.clamp((screen.cfgTicksPerBatch - 5) / 495.0, 0.0, 1.0);
        var speedSlider = new AbstractSliderButton(col1X, y, colW, 20,
                Component.translatable("pavelet.config.ticksPerBatch").append(": " + screen.cfgTicksPerBatch + " b/t"), speedRatio) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.ticksPerBatch").append(": " + screen.cfgTicksPerBatch + " b/t"));
            }

            @Override
            protected void applyValue() {
                screen.cfgTicksPerBatch = 5 + (int) Math.round(this.value * 495.0);
            }
        };
        speedSlider.setTooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.ticksPerBatch.desc")));
        speedSlider.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(speedSlider);

        double segRatio = Math.clamp((screen.cfgMaxSegmentLength - 16) / 240.0, 0.0, 1.0);
        var segSlider = new AbstractSliderButton(col2X, y, colW, 20,
                Component.translatable("pavelet.config.maxSegmentLength").append(": " + screen.cfgMaxSegmentLength), segRatio) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.maxSegmentLength").append(": " + screen.cfgMaxSegmentLength));
            }

            @Override
            protected void applyValue() {
                screen.cfgMaxSegmentLength = 16 + (int) Math.round(this.value * 240.0);
            }
        };
        segSlider.setTooltip(Tooltip.create(remoteAuthoritative ? remoteRuleLockedTooltip() : Component.translatable("pavelet.config.maxSegmentLength.desc")));
        segSlider.active = !remoteAuthoritative;
        screen.addRenderableWidgetHelper(segSlider);

        // Row 4: Max Total Path Length (Full width — locally active on Vanilla Blueprint servers)
        y += 24;
        double totalRatio = Math.clamp((screen.cfgMaxTotalLength - 64) / 1984.0, 0.0, 1.0);
        var totalSlider = new AbstractSliderButton(col1X, y, totalW, 20,
                Component.translatable("pavelet.config.maxTotalPathLength").append(": " + screen.cfgMaxTotalLength), totalRatio) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.maxTotalPathLength").append(": " + screen.cfgMaxTotalLength));
            }

            @Override
            protected void applyValue() {
                screen.cfgMaxTotalLength = 64 + (int) Math.round(this.value * 1984.0);
            }
        };
        totalSlider.setTooltip(Tooltip.create(remoteAuthoritative ? remoteRuleLockedTooltip() : Component.translatable("pavelet.config.maxTotalPathLength.desc")));
        totalSlider.active = !remoteAuthoritative;
        screen.addRenderableWidgetHelper(totalSlider);
    }

    private static void initSurvivalAndSafetyPage(
            PaveletPresetScreen screen,
            int col1X, int col2X, int colW, int totalW,
            int y, boolean remoteAuthoritative, boolean vanillaBlueprintRemote
    ) {
        boolean lockAutoBuildRule = remoteAuthoritative || vanillaBlueprintRemote;
        Component autoBuildLockTooltip = remoteAuthoritative ? remoteRuleLockedTooltip() : blueprintInactiveTooltip();

        // Row 1: Survival Proximity Mode (Left) & Require Correct Tool Type (Right)
        Button proximityBtn = Button.builder(
                Component.translatable("pavelet.config.survivalProximityMode").append(": " + (screen.cfgSurvivalProximityMode ? "ON" : "OFF")), b -> {
            screen.cfgSurvivalProximityMode = !screen.cfgSurvivalProximityMode;
            b.setMessage(Component.translatable("pavelet.config.survivalProximityMode").append(": " + (screen.cfgSurvivalProximityMode ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.survivalProximityMode.desc")))
                .bounds(col1X, y, colW, 20).build();
        proximityBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(proximityBtn);

        Button correctToolBtn = Button.builder(
                Component.translatable("pavelet.config.requireCorrectToolType").append(": " + (screen.cfgRequireCorrectToolType ? "ON" : "OFF")), b -> {
            screen.cfgRequireCorrectToolType = !screen.cfgRequireCorrectToolType;
            b.setMessage(Component.translatable("pavelet.config.requireCorrectToolType").append(": " + (screen.cfgRequireCorrectToolType ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.requireCorrectToolType.desc")))
                .bounds(col2X, y, colW, 20).build();
        correctToolBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(correctToolBtn);

        // Row 2: Survival Reach Distance (Left) & Survival Blocks Per Second (Right)
        y += 24;
        double reachRatio = Math.clamp((screen.cfgSurvivalReachDistance - 2.0) / 4.0, 0.0, 1.0);
        var reachSlider = new AbstractSliderButton(col1X, y, colW, 20,
                Component.translatable("pavelet.config.survivalReachDistance").append(String.format(Locale.ROOT, ": %.1f", screen.cfgSurvivalReachDistance)), reachRatio) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.survivalReachDistance")
                        .append(String.format(Locale.ROOT, ": %.1f", screen.cfgSurvivalReachDistance)));
            }

            @Override
            protected void applyValue() {
                screen.cfgSurvivalReachDistance = 2.0 + Math.round(this.value * 8.0) * 0.5;
            }
        };
        reachSlider.setTooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.survivalReachDistance.desc")));
        reachSlider.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(reachSlider);

        double bpsRatio = Math.clamp((screen.cfgSurvivalBlocksPerSecond - 1) / 9.0, 0.0, 1.0);
        var bpsSlider = new AbstractSliderButton(col2X, y, colW, 20,
                Component.translatable("pavelet.config.survivalBlocksPerSecond").append(": " + screen.cfgSurvivalBlocksPerSecond + "/s"), bpsRatio) {
            @Override
            protected void updateMessage() {
                this.setMessage(Component.translatable("pavelet.config.survivalBlocksPerSecond").append(": " + screen.cfgSurvivalBlocksPerSecond + "/s"));
            }

            @Override
            protected void applyValue() {
                screen.cfgSurvivalBlocksPerSecond = 1 + (int) Math.round(this.value * 9.0);
            }
        };
        bpsSlider.setTooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.survivalBlocksPerSecond.desc")));
        bpsSlider.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(bpsSlider);

        // Row 3: Protect Core Zone (Left — locally active on Vanilla Blueprint servers) & Survival Auto-Build (Right)
        y += 24;
        Button protectCoreBtn = Button.builder(
                Component.translatable("pavelet.config.protectCoreZone").append(": " + (screen.cfgProtectCoreZone ? "ON" : "OFF")), b -> {
            screen.cfgProtectCoreZone = !screen.cfgProtectCoreZone;
            b.setMessage(Component.translatable("pavelet.config.protectCoreZone").append(": " + (screen.cfgProtectCoreZone ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(remoteAuthoritative ? remoteRuleLockedTooltip() : Component.translatable("pavelet.config.protectCoreZone.desc")))
                .bounds(col1X, y, colW, 20).build();
        protectCoreBtn.active = !remoteAuthoritative;
        screen.addRenderableWidgetHelper(protectCoreBtn);

        Button survivalAutoBuildBtn = Button.builder(
                Component.translatable("pavelet.config.allowSurvivalAutoBuild").append(": " + (screen.cfgAllowSurvivalAutoBuild ? "ON" : "OFF")), b -> {
            screen.cfgAllowSurvivalAutoBuild = !screen.cfgAllowSurvivalAutoBuild;
            b.setMessage(Component.translatable("pavelet.config.allowSurvivalAutoBuild").append(": " + (screen.cfgAllowSurvivalAutoBuild ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.allowSurvivalAutoBuild.desc")))
                .bounds(col2X, y, colW, 20).build();
        survivalAutoBuildBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(survivalAutoBuildBtn);

        // Row 4: Allow Custom Player Presets (Full width)
        y += 24;
        Button customPresetsBtn = Button.builder(
                Component.translatable("pavelet.config.allowCustomPlayerPresets").append(": " + (screen.cfgAllowCustomPlayerPresets ? "ON" : "OFF")), b -> {
            screen.cfgAllowCustomPlayerPresets = !screen.cfgAllowCustomPlayerPresets;
            b.setMessage(Component.translatable("pavelet.config.allowCustomPlayerPresets").append(": " + (screen.cfgAllowCustomPlayerPresets ? "ON" : "OFF")));
        }).tooltip(Tooltip.create(lockAutoBuildRule ? autoBuildLockTooltip : Component.translatable("pavelet.config.allowCustomPlayerPresets.desc")))
                .bounds(col1X, y, totalW, 20).build();
        customPresetsBtn.active = !lockAutoBuildRule;
        screen.addRenderableWidgetHelper(customPresetsBtn);
    }
}
