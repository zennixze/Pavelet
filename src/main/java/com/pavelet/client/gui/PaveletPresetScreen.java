package com.pavelet.client.gui;

import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.util.PaveletMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 100% Native Minecraft Screen for Pavelet configuration & presets management.
 * Uses an in-memory draft model so Cancel reliably discards all edits until Save & Apply.
 */
public class PaveletPresetScreen extends Screen {

    public static final String KOFI_URL = "https://ko-fi.com/zennixze";

    private final Screen parent;
    private int activeTab = 0; // 0: Presets, 1: Visuals, 2: Gameplay, 3: Materials

    // Tab 0: Presets draft state (in-memory until Save & Apply)
    List<PathPreset> presets = new ArrayList<>();
    final Set<Identifier> dirtyPresetIds = new LinkedHashSet<>();
    final Set<Identifier> deletedPresetIds = new LinkedHashSet<>();
    final Set<Identifier> resetPresetIds = new LinkedHashSet<>();
    int selectedIndex = 0;
    EditBox nameInput;
    EditBox newBlockInput;
    String activeName = "";
    int activeRadius = 3;
    double activeNoise = 0.15;
    double activeJitter = 0.40;
    boolean activeClearFoliage = true;
    boolean activeTerraform = true;
    String activeReplaceableTag = "#pavelet:natural_terrains";
    List<PaletteEntry> activePalette = new ArrayList<>();
    boolean activePresetEdited = false;
    boolean activePresetSelectionChanged = false;
    boolean activeRadiusEdited = false;
    int presetPageOffset = 0;
    int palettePageOffset = 0;
    final List<PaletteRowRenderer.PaletteIconSlot> paletteIconSlots = new ArrayList<>();

    // Tab 1: Visuals state
    boolean cfgShowWaypointPreview;
    boolean cfgShowWaypointWidthPreview;
    boolean cfgShowGhostLine;
    String cfgGhostBlockStyle;
    float cfgGhostBlockOpacity;
    boolean cfgShowCoopPreviews;
    boolean cfgShowContextualHud;
    boolean cfgShowActionBar;
    boolean cfgInterceptScroll;
    boolean cfgInvertScroll;
    boolean cfgEnableAutoPick;
    boolean cfgConfirmBeforeBuild;

    // --- Tab 2: Gameplay State ---
    int gameplayPage = 0;
    EditBox cfgDefaultToolInput;
    String cfgDefaultTool;
    boolean cfgToolEdited = false;
    int cfgDefaultRadius;
    boolean cfgDefaultRadiusEdited = false;
    int cfgTicksPerBatch;
    int cfgMaxSegmentLength;
    int cfgMaxTotalLength;
    boolean cfgRequireMaterials;
    boolean cfgConsumeDurability;
    boolean cfgSurvivalProximityMode;
    double cfgSurvivalReachDistance;
    int cfgSurvivalBlocksPerSecond;
    boolean cfgRequireCorrectToolType;
    boolean cfgProtectCoreZone;
    boolean cfgAllowSurvivalAutoBuild;
    boolean cfgAllowCustomPlayerPresets;

    public PaveletPresetScreen(Screen parent) {
        super(Component.translatableWithFallback("pavelet.config.title", "Pavelet Configuration"));
        this.parent = parent;
        loadConfigState();
        refreshPresetList();
    }

    public Font getFont() {
        return this.font;
    }

    public Minecraft getMinecraftInstance() {
        return this.minecraft;
    }

    boolean isRemoteAuthoritativeServer() {
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        return PaveletGameplayTabHelper.isRemoteServerConnection(mc) && PaveletServerState.isServerAuthoritative();
    }

    boolean canUsePersonalPresets() {
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        return !isRemoteAuthoritativeServer() || PaveletServerState.canUsePersonalPresets(mc);
    }

    /**
     * Returns true when the entire Path Presets tab is read-only (remote authoritative server
     * with custom player presets disabled and not in Visual Blueprint mode).
     */
    boolean isRemoteServerPresetsLocked() {
        return isRemoteAuthoritativeServer() && !canUsePersonalPresets();
    }

    /**
     * Returns true when the currently selected preset cannot be edited (either the whole tab is locked,
     * or the selected preset is owned by the remote server).
     */
    boolean isSelectedPresetReadOnly() {
        if (isRemoteServerPresetsLocked()) {
            return true;
        }
        if (isRemoteAuthoritativeServer() && !presets.isEmpty() && selectedIndex >= 0 && selectedIndex < presets.size()) {
            PathPreset current = presets.get(selectedIndex);
            return current != null && PathPresetManager.isServerPreset(current.id());
        }
        return false;
    }

    <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidgetHelper(T widget) {
        return this.addRenderableWidget(widget);
    }

    <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderable(T renderable) {
        return this.addRenderableWidget(renderable);
    }

    void refreshScreen() {
        this.rebuildWidgets();
    }

    private void loadConfigState() {
        PaveletConfig.load();
        PaveletConfig localConfig = PaveletConfig.getInstance();
        Minecraft mc = Minecraft.getInstance();
        boolean remoteServer = PaveletGameplayTabHelper.isRemoteServerConnection(mc);
        PaveletConfig ruleSource = (remoteServer && PaveletServerState.isServerAuthoritative())
                ? PaveletServerState.getEffectiveConfig()
                : localConfig;

        this.cfgShowWaypointPreview = localConfig.showWaypointPreview;
        this.cfgShowWaypointWidthPreview = localConfig.showWaypointWidthPreview;
        this.cfgShowGhostLine = localConfig.showDynamicGhostLine;
        this.cfgGhostBlockStyle = PaveletConfig.normalizeGhostStyle(localConfig.ghostBlockStyle);
        this.cfgGhostBlockOpacity = localConfig.ghostBlockOpacity;
        this.cfgShowCoopPreviews = localConfig.showCoopPreviews;
        this.cfgShowContextualHud = localConfig.showContextualHud;
        this.cfgShowActionBar = localConfig.showActionBarFeedback;
        this.cfgInterceptScroll = localConfig.interceptMouseScroll;
        this.cfgInvertScroll = localConfig.invertScrollDirection;
        this.cfgEnableAutoPick = localConfig.enableBlueprintAutoPick;
        this.cfgConfirmBeforeBuild = localConfig.confirmBeforeBuild;

        this.cfgDefaultTool = localConfig.defaultTool;
        this.cfgDefaultRadius = localConfig.defaultRadius;
        this.cfgTicksPerBatch = ruleSource.ticksPerBatch;
        this.cfgMaxSegmentLength = ruleSource.maxSegmentLength;
        this.cfgMaxTotalLength = ruleSource.maxTotalPathLength;
        this.cfgRequireMaterials = ruleSource.requireMaterialsInSurvival;
        this.cfgConsumeDurability = ruleSource.consumeToolDurability;
        this.cfgSurvivalProximityMode = ruleSource.survivalProximityMode;
        this.cfgSurvivalReachDistance = ruleSource.survivalReachDistance;
        this.cfgSurvivalBlocksPerSecond = ruleSource.survivalBlocksPerSecond;
        this.cfgRequireCorrectToolType = ruleSource.requireCorrectToolType;
        this.cfgProtectCoreZone = ruleSource.protectCoreZone;
        this.cfgAllowSurvivalAutoBuild = ruleSource.allowSurvivalAutoBuild;
        this.cfgAllowCustomPlayerPresets = ruleSource.allowCustomPlayerPresets;
    }

    void refreshPresetList() {
        this.presets = new ArrayList<>(PathPresetManager.getAvailablePresets(canUsePersonalPresets()));
        this.presets.sort(Comparator.comparing(p -> p.id().toString()));
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            var data = ClientInteractionHandler.getPlayerData(mc.player);
            Identifier activeId = data.activePreset();
            if (activeId != null) {
                int idx = findPresetIndex(activeId);
                if (idx >= 0) {
                    this.selectedIndex = idx;
                }
            }
        }
        if (this.selectedIndex >= this.presets.size()) {
            this.selectedIndex = Math.max(0, this.presets.size() - 1);
        }
        loadSelectedPresetState();
    }

    int findPresetIndex(Identifier presetId) {
        if (presetId == null) {
            return -1;
        }
        for (int i = 0; i < this.presets.size(); i++) {
            if (presetId.equals(this.presets.get(i).id())) {
                return i;
            }
        }
        return -1;
    }

    void sortDraftPresetsPreservingSelection(Identifier targetId) {
        this.presets.sort(Comparator.comparing(p -> p.id().toString()));
        int idx = findPresetIndex(targetId);
        this.selectedIndex = idx >= 0 ? idx : Math.max(0, Math.min(this.selectedIndex, this.presets.size() - 1));
    }

    void loadSelectedPresetState() {
        if (presets.isEmpty() || selectedIndex < 0 || selectedIndex >= presets.size()) {
            return;
        }
        PathPreset current = presets.get(selectedIndex);
        this.activeName = current.name() != null ? current.name() : "";
        this.activeRadius = current.defaultRadius();
        this.activeNoise = current.noiseScale();
        this.activeJitter = current.edgeJitter();
        this.activeClearFoliage = current.clearFoliage();
        this.activeTerraform = current.terraformSteepSections();
        this.activeReplaceableTag = (current.replaceableTag() != null && !current.replaceableTag().isBlank())
                ? current.replaceableTag()
                : "#pavelet:natural_terrains";
        this.activePalette = new ArrayList<>(current.palette());
        this.activePresetEdited = false;
        this.activeRadiusEdited = false;
        this.palettePageOffset = 0;
    }

    /**
     * Commits current Tab 0 editor widgets into the in-memory draft list without touching disk.
     */
    void commitCurrentDraftToMemory() {
        if (isSelectedPresetReadOnly() || presets.isEmpty() || selectedIndex < 0 || selectedIndex >= presets.size()) {
            return;
        }
        if (!activePresetEdited) {
            return;
        }
        if (activePalette.isEmpty()) {
            activePalette.add(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.ANY));
        }

        PathPreset cur = presets.get(selectedIndex);
        String name = (activeName != null && !activeName.isBlank()) ? activeName.trim() : cur.name();

        PathPreset updated = new PathPreset(
                cur.id(),
                cur.formatVersion(),
                name,
                cur.translationKey(),
                cur.seed(),
                activeRadius,
                activeNoise,
                activeJitter,
                activeReplaceableTag,
                cur.fillBlock(),
                activeTerraform,
                activeClearFoliage,
                new ArrayList<>(activePalette)
        );

        presets.set(selectedIndex, updated);
        dirtyPresetIds.add(updated.id());
        resetPresetIds.remove(updated.id());
        deletedPresetIds.remove(updated.id());
        activePresetEdited = false;
    }

    private Component formatTabLabel(int tabIndex, Component baseLabel) {
        if (activeTab == tabIndex) {
            return PaveletMessages.styled("[ ", ChatFormatting.YELLOW).append(baseLabel).append(" ]");
        }
        return baseLabel;
    }

    @Override
    protected void init() {
        super.init();
        this.clearWidgets();
        this.paletteIconSlots.clear();

        Component statusBadge;
        if (this.minecraft == null || this.minecraft.level == null) {
            statusBadge = Component.literal(" ")
                    .append(PaveletMessages.styled("[", ChatFormatting.GRAY))
                    .append(Component.translatableWithFallback("pavelet.gui.badge.local_config", "Local Config").withStyle(ChatFormatting.AQUA))
                    .append(PaveletMessages.styled("]", ChatFormatting.GRAY));
        } else if (PaveletServerState.isBlueprintMode()) {
            boolean autoPick = PaveletConfig.getInstance().enableBlueprintAutoPick;
            statusBadge = Component.literal(" ")
                    .append(PaveletMessages.styled("[", ChatFormatting.GRAY))
                    .append(autoPick
                            ? Component.translatableWithFallback("pavelet.gui.badge.blueprint_autopick", "Blueprint • Auto-Pick").withStyle(ChatFormatting.YELLOW)
                            : Component.translatableWithFallback("pavelet.gui.badge.blueprint_visual", "Blueprint • Visual Only").withStyle(ChatFormatting.GREEN))
                    .append(PaveletMessages.styled("]", ChatFormatting.GRAY));
        } else if (this.minecraft.player != null && PaveletServerState.isVisualBlueprintOnly(this.minecraft.player)) {
            statusBadge = Component.literal(" ")
                    .append(PaveletMessages.styled("[", ChatFormatting.GRAY))
                    .append(Component.translatableWithFallback("pavelet.gui.badge.server_visual", "Server • Visual Blueprint").withStyle(ChatFormatting.YELLOW))
                    .append(PaveletMessages.styled("]", ChatFormatting.GRAY));
        } else {
            statusBadge = Component.literal(" ")
                    .append(PaveletMessages.styled("[", ChatFormatting.GRAY))
                    .append(Component.translatableWithFallback("pavelet.gui.badge.server_active", "Server Active").withStyle(ChatFormatting.GREEN))
                    .append(PaveletMessages.styled("]", ChatFormatting.GRAY));
        }
        Component titleComp = Component.translatable("pavelet.config.title").append(statusBadge);
        int titleW = this.font.width(titleComp);
        int titleX = this.width / 2 - titleW / 2;
        this.addRenderableWidget(new StringWidget(titleX, 6, titleW, 12, titleComp, this.font));

        int tabY = 22;
        int tabW = Math.max(68, Math.min(105, (this.width - 32) / 4));
        int startTabX = this.width / 2 - (tabW * 4 + 12) / 2;

        this.addRenderableWidget(Button.builder(
                formatTabLabel(0, Component.translatable("pavelet.config.category.presets")), b -> {
            if (activeTab == 0) commitCurrentDraftToMemory();
            activeTab = 0;
            this.rebuildWidgets();
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.category.presets.tooltip")))
                .bounds(startTabX, tabY, tabW, 18).build());

        this.addRenderableWidget(Button.builder(
                formatTabLabel(1, Component.translatable("pavelet.config.category.visual_controls")), b -> {
            if (activeTab == 0) commitCurrentDraftToMemory();
            activeTab = 1;
            this.rebuildWidgets();
        }).tooltip(Tooltip.create(Component.translatable("pavelet.config.category.visual_controls.tooltip")))
                .bounds(startTabX + tabW + 4, tabY, tabW, 18).build());

        this.addRenderableWidget(Button.builder(
                formatTabLabel(2, Component.translatable("pavelet.config.category.gameplay_server")), b -> {
            if (activeTab == 0) commitCurrentDraftToMemory();
            activeTab = 2;
            this.rebuildWidgets();
        }).tooltip(Tooltip.create(Component.translatableWithFallback(
                "pavelet.config.category.gameplay_server.tooltip",
                "Configure survival material costs, tool durability, generation speed, and path limits.")))
                .bounds(startTabX + (tabW + 4) * 2, tabY, tabW, 18).build());

        this.addRenderableWidget(Button.builder(
                formatTabLabel(3, Component.translatable("pavelet.config.category.materials")), b -> {
            if (activeTab == 0) commitCurrentDraftToMemory();
            activeTab = 3;
            this.rebuildWidgets();
        }).tooltip(Tooltip.create(Component.translatableWithFallback(
                "pavelet.config.category.materials.tooltip",
                "View live survival material checklist, stack counts, and deficit status.")))
                .bounds(startTabX + (tabW + 4) * 3, tabY, tabW, 18).build());

        switch (activeTab) {
            case 0 -> PaveletPresetEditorTabHelper.initPresetsTab(this);
            case 1 -> PaveletVisualsTabHelper.initVisualsTab(this);
            case 2 -> PaveletGameplayTabHelper.initGameplayTab(this);
            case 3 -> PaveletMaterialTabHelper.initMaterialsTab(this.minecraft,
                    (selectedIndex >= 0 && selectedIndex < presets.size()) ? presets.get(selectedIndex) : null,
                    this.font, this.width, this.height, this::addRenderableWidget);
        }

        int bottomY = this.height - 24;
        int bottomBtnW = Math.max(85, Math.min(120, this.width / 4));

        this.addRenderableWidget(Button.builder(
                Component.translatableWithFallback("pavelet.gui.btn.save_apply", "Save & Apply"), b -> {
            PaveletScreenSaveHelper.saveAllSettings(this);
            ClientCompat.setScreen(this.minecraft, this.parent);
        }).tooltip(Tooltip.create(Component.translatableWithFallback(
                "pavelet.gui.btn.save_apply.tooltip",
                "Save all configuration and preset changes to disk and apply immediately.")))
                .bounds(this.width / 2 - bottomBtnW - 6, bottomY, bottomBtnW, 18).build());

        this.addRenderableWidget(Button.builder(
                Component.translatableWithFallback("pavelet.gui.btn.cancel", "Cancel"), b -> {
            ClientCompat.setScreen(this.minecraft, this.parent);
        }).tooltip(Tooltip.create(Component.translatableWithFallback(
                "pavelet.gui.btn.cancel.tooltip",
                "Discard all unsaved changes and return to previous screen.")))
                .bounds(this.width / 2 + 6, bottomY, bottomBtnW, 18).build());

        // Subtle optional Ko-fi support link in the bottom-right corner (auto-compacts or hides on narrow widths)
        int cancelRight = this.width / 2 + 6 + bottomBtnW;
        int rightSpace = this.width - cancelRight - 14;
        URI kofiUri = URI.create(KOFI_URL);
        if (rightSpace >= 50) {
            int kofiW = Math.min(54, rightSpace);
            this.addRenderableWidget(Button.builder(
                    PaveletMessages.styled("♥ ", ChatFormatting.LIGHT_PURPLE).append(PaveletMessages.styled("Ko-fi", ChatFormatting.WHITE)),
                    ConfirmLinkScreen.confirmLink(this, kofiUri, true)
            ).tooltip(Tooltip.create(Component.translatable("pavelet.config.kofi.tooltip")))
                    .bounds(this.width - kofiW - 8, bottomY, kofiW, 18).build());
        } else if (rightSpace >= 20) {
            int kofiW = 20;
            this.addRenderableWidget(Button.builder(
                    PaveletMessages.styled("♥", ChatFormatting.LIGHT_PURPLE),
                    ConfirmLinkScreen.confirmLink(this, kofiUri, true)
            ).tooltip(Tooltip.create(Component.translatable("pavelet.config.kofi.tooltip")))
                    .bounds(this.width - kofiW - 8, bottomY, kofiW, 18).build());
        }
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor extractor) {
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
    *///?}
        if (activeTab == 0) {
            int leftWidth = Math.max(105, Math.min(145, this.width * 3 / 10));
            extractor.fill(leftWidth, 44, leftWidth + 1, this.height - 28, 0x55AAAAAA);
        } else if (activeTab == 3 && this.minecraft != null && this.minecraft.player != null && this.minecraft.level != null) {
            int tableW = Math.min(410, this.width - 20);
            int tableLeft = (this.width - tableW) / 2;
            int tableTop = 74;
            int tableBottom = this.height - 30;
            if (tableBottom > tableTop + 20) {
                extractor.fill(tableLeft, tableTop, tableLeft + tableW, tableBottom, 0x88000000);
                extractor.fill(tableLeft, tableTop, tableLeft + tableW, tableTop + 16, 0xAA222A35);
                extractor.fill(tableLeft, tableTop, tableLeft + tableW, tableTop + 1, 0xFF445566);
                extractor.fill(tableLeft, tableBottom - 1, tableLeft + tableW, tableBottom, 0xFF445566);
                extractor.fill(tableLeft, tableTop, tableLeft + 1, tableBottom, 0xFF445566);
                extractor.fill(tableLeft + tableW - 1, tableTop, tableLeft + tableW, tableBottom, 0xFF445566);
            }
        }

        // Advance stratum so all native widgets render strictly above screen background fills
        extractor.nextStratum();
        //? if >=26.4 {
        super.extractRenderState(extractor);
        //?} else {
        /*super.extractRenderState(extractor, mouseX, mouseY, delta);
        *///?}

        // Render palette 3D block icons in a dedicated post-widget stratum so 9-slice button sprites
        // and GUI batching mods (e.g. ImmediatelyFast / Iris) can never occlude the item icons
        if (activeTab == 0 && !paletteIconSlots.isEmpty()) {
            extractor.nextStratum();
            PaletteRowRenderer.renderPaletteIcons(this, extractor);
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }
}
