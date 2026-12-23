package com.pavelet.client.gui;

import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.data.preset.PresetDiskIO;
import com.pavelet.data.preset.PresetValidator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Initializes the Presets & Palette editor tab controls for {@link PaveletPresetScreen}.
 * All edits operate on the screen's in-memory draft until Save & Apply is clicked.
 */
public final class PaveletPresetEditorTabHelper {

    private static final List<String> REPLACEABLE_TAG_PRESETS = PresetValidator.GUI_REPLACEABLE_TAG_LIST;

    private static final Component REMOTE_PRESET_LOCKED_TOOLTIP = Component.literal(
            "Managed by the remote server (read-only in multiplayer). You can still select presets to activate."
    );

    private static final Component SERVER_PRESET_COPY_TOOLTIP = Component.literal(
            "Server preset (read-only). Click Copy to create an editable personal copy."
    );

    private PaveletPresetEditorTabHelper() {}

    /**
     * Generates a unique preset Identifier within the pavelet namespace without colliding
     * against existing draft presets or registered manager presets.
     */
    public static Identifier generateUniquePresetId(String basePath, List<PathPreset> draftPresets) {
        String sanitized = (basePath == null || basePath.isBlank())
                ? "custom_path"
                : basePath.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_/-]", "_");
        if (sanitized.length() > 48) {
            sanitized = sanitized.substring(0, 48).replaceAll("_+$", "");
            if (sanitized.isBlank()) {
                sanitized = "custom_path";
            }
        }
        Set<Identifier> used = new HashSet<>();
        if (draftPresets != null) {
            for (PathPreset p : draftPresets) {
                if (p != null && p.id() != null) {
                    used.add(p.id());
                }
            }
        }
        boolean remoteMerged = PathPresetManager.isRemoteMergedMode();
        Identifier candidate = Identifier.fromNamespaceAndPath("pavelet", sanitized);
        if (!used.contains(candidate) && !PathPresetManager.hasClientPreset(candidate)
                && (!remoteMerged || !PresetDiskIO.presetFileExists(candidate))) {
            return candidate;
        }
        int suffix = 2;
        while (true) {
            candidate = Identifier.fromNamespaceAndPath("pavelet", sanitized + "_" + suffix);
            if (!used.contains(candidate) && !PathPresetManager.hasClientPreset(candidate)
                    && (!remoteMerged || !PresetDiskIO.presetFileExists(candidate))) {
                return candidate;
            }
            suffix++;
        }
    }

    public static String cycleReplaceableTag(String currentTag) {
        if (currentTag == null || currentTag.isBlank()) {
            return REPLACEABLE_TAG_PRESETS.get(0);
        }
        String trimmed = currentTag.trim();
        // Treat legacy #c:soils as equivalent to Soils (#pavelet:whitelisted_soils) so one click advances to Stones
        if ("#c:soils".equals(trimmed)) {
            trimmed = "#pavelet:whitelisted_soils";
        }
        int idx = REPLACEABLE_TAG_PRESETS.indexOf(trimmed);
        if (idx < 0) {
            return REPLACEABLE_TAG_PRESETS.get(0);
        }
        return REPLACEABLE_TAG_PRESETS.get((idx + 1) % REPLACEABLE_TAG_PRESETS.size());
    }

    public static String buildClampedCopyName(String baseName) {
        String clean = (baseName == null || baseName.isBlank()) ? "Custom Path" : baseName.trim();
        String suffix = " (Copy)";
        int maxBaseLen = PresetValidator.MAX_NAME_LENGTH - suffix.length();
        if (clean.length() > maxBaseLen) {
            clean = clean.substring(0, maxBaseLen).trim();
        }
        return clean + suffix;
    }

    public static String formatTagShortLabel(String tag) {
        if (tag == null || tag.isBlank()) {
            return "Natural";
        }
        return switch (tag.trim()) {
            case "#pavelet:natural_terrains" -> "Natural";
            case "#pavelet:whitelisted_soils", "#c:soils" -> "Soils";
            case "#c:stones" -> "Stones";
            case "#c:sands" -> "Sands";
            case "#c:gravels" -> "Gravels";
            default -> {
                String clean = tag.startsWith("#") ? tag.substring(1) : tag;
                int colon = clean.indexOf(':');
                String shortPart = colon >= 0 ? clean.substring(colon + 1) : clean;
                yield shortPart.length() > 9 ? shortPart.substring(0, 8) + "." : shortPart;
            }
        };
    }

    public static Component formatGroundTooltip(String tag) {
        String clean = (tag == null || tag.isBlank()) ? "#pavelet:natural_terrains" : tag.trim();
        String desc = switch (clean) {
            case "#pavelet:natural_terrains" ->
                    "Replaceable ground: Natural (" + clean + ")\nAll natural Overworld, Nether & End terrain (protects farmland & crafted stone/brick structures).\nClick to cycle.";
            case "#pavelet:whitelisted_soils", "#c:soils" ->
                    "Replaceable ground: Soils (" + clean + ")\nGrass, dirt, coarse/rooted dirt, podzol, mycelium, mud, dirt path & moss (protects farmland).\nClick to cycle.";
            case "#c:stones" ->
                    "Replaceable ground: Stones (" + clean + ")\nNatural uncut stones only (stone, deepslate, andesite, diorite, granite, tuff).\nClick to cycle.";
            case "#c:sands" ->
                    "Replaceable ground: Sands (" + clean + ")\nSand, red sand, and suspicious sand.\nClick to cycle.";
            case "#c:gravels" ->
                    "Replaceable ground: Gravels (" + clean + ")\nGravel and suspicious gravel.\nClick to cycle.";
            default -> "Replaceable ground: " + clean + "\nClick to cycle.";
        };
        return Component.literal(desc);
    }

    public static void initPresetsTab(PaveletPresetScreen screen) {
        boolean remoteAuthoritative = screen.isRemoteAuthoritativeServer();
        boolean allPresetsLocked = screen.isRemoteServerPresetsLocked();
        boolean readOnlySelected = screen.isSelectedPresetReadOnly();
        boolean canCreatePersonal = !allPresetsLocked;
        int leftWidth = Math.max(105, Math.min(145, screen.width * 3 / 10));
        int listTop = 46;
        int listHeight = screen.height - 76;

        // Left Panel: Preset List
        int maxVisiblePresets = Math.max(2, (listHeight - (screen.presets.size() > 2 ? 46 : 26)) / 20);
        if (screen.presetPageOffset > Math.max(0, screen.presets.size() - maxVisiblePresets)) {
            screen.presetPageOffset = Math.max(0, screen.presets.size() - maxVisiblePresets);
        }
        if (screen.presetPageOffset < 0) {
            screen.presetPageOffset = 0;
        }

        int btnW = leftWidth - 16;
        int btnY = listTop;
        for (int i = 0; i < maxVisiblePresets && (i + screen.presetPageOffset) < screen.presets.size(); i++) {
            final int index = i + screen.presetPageOffset;
            PathPreset p = screen.presets.get(index);
            boolean isSelected = (index == screen.selectedIndex);
            boolean isPersonalEntry = remoteAuthoritative && !PathPresetManager.isServerPreset(p.id());
            String displayName = PaveletHudOverlay.resolvePresetDisplayName(p, p.id());
            String prefix = (isSelected ? "▶ " : "") + (isPersonalEntry ? "★ " : "");
            String title = prefix + displayName;
            int maxTextW = btnW - 8;
            if (screen.getFont().width(title) > maxTextW) {
                while (title.length() > 2 && screen.getFont().width(title + "..") > maxTextW) {
                    title = title.substring(0, title.length() - 1);
                }
                title = title + "..";
            }

            String tooltipOrigin = remoteAuthoritative
                    ? (isPersonalEntry ? " [Personal]" : " [Server]")
                    : "";
            screen.addRenderableWidgetHelper(Button.builder(Component.literal(title), b -> {
                screen.commitCurrentDraftToMemory();
                screen.selectedIndex = index;
                screen.activePresetSelectionChanged = true;
                screen.loadSelectedPresetState();
                screen.refreshScreen();
            }).tooltip(Tooltip.create(Component.literal("Select preset: " + displayName + " (" + p.id() + ")" + tooltipOrigin)))
                    .bounds(8, btnY, btnW, 18).build());

            btnY += 19;
        }

        if (screen.presets.size() > maxVisiblePresets) {
            int navBtnW = (leftWidth - 20) / 2;
            screen.addRenderableWidgetHelper(Button.builder(Component.literal("▲"), b -> {
                if (screen.presetPageOffset > 0) {
                    screen.presetPageOffset--;
                    screen.refreshScreen();
                }
            }).tooltip(Tooltip.create(Component.literal("Previous presets page")))
                    .bounds(8, btnY + 2, navBtnW, 16).build());

            screen.addRenderableWidgetHelper(Button.builder(Component.literal("▼"), b -> {
                if (screen.presetPageOffset < screen.presets.size() - maxVisiblePresets) {
                    screen.presetPageOffset++;
                    screen.refreshScreen();
                }
            }).tooltip(Tooltip.create(Component.literal("Next presets page")))
                    .bounds(8 + navBtnW + 4, btnY + 2, navBtnW, 16).build());
        }

        // Left Action Buttons: [+ New], [Copy], & [Reset / Delete]
        int actionBtnY = screen.height - 48;
        int btnSpacing = 2;
        int leftBtnW = Math.max(24, (leftWidth - 16 - 2 * btnSpacing) / 3);
        int x1 = 8;
        int x2 = x1 + leftBtnW + btnSpacing;
        int x3 = x2 + leftBtnW + btnSpacing;
        int btn3W = (leftWidth - 8) - x3;

        Button newBtn = Button.builder(Component.literal("+ New"), b -> {
            screen.commitCurrentDraftToMemory();
            Identifier newId = generateUniquePresetId("custom_path_1", screen.presets);
            String displaySuffix = newId.getPath().replace("custom_path_", "");
            PathPreset newPreset = new PathPreset(
                    newId,
                    1,
                    "New Path " + displaySuffix,
                    "preset.pavelet." + newId.getPath(),
                    (long) (Math.random() * 100000L),
                    3,
                    0.15,
                    0.40,
                    "#pavelet:natural_terrains",
                    Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                    true,
                    true,
                    new ArrayList<>(List.of(
                            new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 70.0, PlacementZone.CORE),
                            new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 30.0, PlacementZone.EDGE)
                    ))
            );
            screen.presets.add(newPreset);
            screen.dirtyPresetIds.add(newId);
            screen.deletedPresetIds.remove(newId);
            screen.activePresetSelectionChanged = true;
            screen.sortDraftPresetsPreservingSelection(newId);
            screen.loadSelectedPresetState();
            screen.refreshScreen();
        }).tooltip(Tooltip.create(!canCreatePersonal ? REMOTE_PRESET_LOCKED_TOOLTIP
                : Component.literal(remoteAuthoritative
                        ? "Create a new personal custom path preset (saved locally & synced on Save & Apply)."
                        : "Create a new custom path preset (saved on Save & Apply).")))
                .bounds(x1, actionBtnY, leftBtnW, 18).build();
        newBtn.active = canCreatePersonal;
        screen.addRenderableWidgetHelper(newBtn);

        Button copyBtn = Button.builder(Component.literal("Copy"), b -> {
            if (!screen.presets.isEmpty()) {
                screen.commitCurrentDraftToMemory();
                PathPreset cur = screen.presets.get(screen.selectedIndex);
                Identifier copyId = generateUniquePresetId(cur.id().getPath() + "_copy", screen.presets);
                String copyName = buildClampedCopyName(cur.name());
                String safeTag = (remoteAuthoritative && !PresetValidator.isSafeReplaceableTag(cur.replaceableTag()))
                        ? "#pavelet:natural_terrains"
                        : cur.replaceableTag();
                Identifier safeFill = (remoteAuthoritative && !PresetValidator.isAllowedPaletteBlock(cur.fillBlock()))
                        ? Identifier.fromNamespaceAndPath("minecraft", "dirt")
                        : cur.fillBlock();
                double safeNoise = Math.clamp(cur.noiseScale(), PresetValidator.MIN_NOISE_SCALE, PresetValidator.MAX_NOISE_SCALE);
                List<PaletteEntry> copiedPalette = new ArrayList<>();
                for (PaletteEntry entry : cur.palette()) {
                    if (copiedPalette.size() >= PresetValidator.MAX_PALETTE_ENTRIES) {
                        break;
                    }
                    if (!remoteAuthoritative || PresetValidator.isAllowedPaletteBlock(entry.blockId())) {
                        copiedPalette.add(entry);
                    }
                }
                if (copiedPalette.isEmpty()) {
                    copiedPalette.add(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.ANY));
                }
                PathPreset copy = new PathPreset(
                        copyId,
                        1,
                        copyName,
                        "preset.pavelet." + copyId.getPath(),
                        (long) (Math.random() * 100000L),
                        cur.defaultRadius(),
                        safeNoise,
                        cur.edgeJitter(),
                        safeTag,
                        safeFill,
                        cur.terraformSteepSections(),
                        cur.clearFoliage(),
                        copiedPalette
                );
                screen.presets.add(copy);
                screen.dirtyPresetIds.add(copyId);
                screen.deletedPresetIds.remove(copyId);
                screen.activePresetSelectionChanged = true;
                screen.sortDraftPresetsPreservingSelection(copyId);
                screen.loadSelectedPresetState();
                screen.refreshScreen();
            }
        }).tooltip(Tooltip.create(!canCreatePersonal ? REMOTE_PRESET_LOCKED_TOOLTIP
                : Component.literal(remoteAuthoritative
                        ? "Duplicate the selected preset into an editable personal preset."
                        : "Duplicate the selected preset into a new custom preset.")))
                .bounds(x2, actionBtnY, leftBtnW, 18).build();
        copyBtn.active = canCreatePersonal && !screen.presets.isEmpty();
        screen.addRenderableWidgetHelper(copyBtn);

        PathPreset selectedPreset = (!screen.presets.isEmpty() && screen.selectedIndex >= 0 && screen.selectedIndex < screen.presets.size())
                ? screen.presets.get(screen.selectedIndex) : null;
        boolean isBuiltin = selectedPreset != null && PathPresetManager.isBuiltinPreset(selectedPreset.id());
        boolean isDatapack = selectedPreset != null && PathPresetManager.isDatapackPreset(selectedPreset.id());
        boolean isServerOwned = remoteAuthoritative && selectedPreset != null && PathPresetManager.isServerPreset(selectedPreset.id());
        Component lockedFieldTooltip = allPresetsLocked ? REMOTE_PRESET_LOCKED_TOOLTIP : SERVER_PRESET_COPY_TOOLTIP;

        if (isBuiltin) {
            Button resetBtn = Button.builder(Component.literal("Reset"), b -> {
                if (screen.getMinecraftInstance() != null && screen.getMinecraftInstance().gui != null && selectedPreset != null) {
                    String displayName = PaveletHudOverlay.resolvePresetDisplayName(selectedPreset, selectedPreset.id());
                    screen.getMinecraftInstance().gui.setScreen(new ConfirmScreen(
                            confirmed -> {
                                if (confirmed) {
                                    PathPreset original = PresetDiskIO.loadSingleBuiltinPreset(selectedPreset.id());
                                    if (original != null) {
                                        screen.presets.set(screen.selectedIndex, original);
                                        screen.resetPresetIds.add(original.id());
                                        screen.dirtyPresetIds.remove(original.id());
                                        screen.loadSelectedPresetState();
                                    }
                                }
                                if (screen.getMinecraftInstance() != null && screen.getMinecraftInstance().gui != null) {
                                    screen.getMinecraftInstance().gui.setScreen(screen);
                                }
                            },
                            Component.literal("Reset Built-in Preset"),
                            Component.literal("Restore '" + displayName + "' (" + selectedPreset.id() + ") to its default settings?"),
                            Component.literal("Reset"),
                            Component.literal("Cancel")
                    ));
                }
            }).tooltip(Tooltip.create(remoteAuthoritative ? lockedFieldTooltip
                    : Component.literal("Built-in preset cannot be deleted. Click to restore its default JAR configuration.")))
                    .bounds(x3, actionBtnY, btn3W, 18).build();
            resetBtn.active = !remoteAuthoritative;
            screen.addRenderableWidgetHelper(resetBtn);
        } else {
            String deleteLabel = btn3W < 34 ? "Del" : "Delete";
            boolean canDelete = !readOnlySelected && !isServerOwned && !isDatapack && screen.presets.size() > 1 && selectedPreset != null;
            Component deleteTooltip;
            if (allPresetsLocked) {
                deleteTooltip = REMOTE_PRESET_LOCKED_TOOLTIP;
            } else if (isServerOwned) {
                deleteTooltip = SERVER_PRESET_COPY_TOOLTIP;
            } else if (isDatapack) {
                deleteTooltip = Component.literal("Datapack preset cannot be deleted in-game. Click Copy to customize a local copy.");
            } else if (screen.presets.size() <= 1) {
                deleteTooltip = Component.literal("Cannot delete the last remaining preset.");
            } else {
                deleteTooltip = Component.literal("Delete this custom preset (applied on Save & Apply).");
            }
            Button deleteBtn = Button.builder(Component.literal(deleteLabel), b -> {
                if (canDelete && screen.getMinecraftInstance() != null && screen.getMinecraftInstance().gui != null) {
                    PathPreset toDelete = screen.presets.get(screen.selectedIndex);
                    screen.getMinecraftInstance().gui.setScreen(new ConfirmScreen(
                            confirmed -> {
                                if (confirmed) {
                                    screen.presets.remove(screen.selectedIndex);
                                    screen.deletedPresetIds.add(toDelete.id());
                                    screen.dirtyPresetIds.remove(toDelete.id());
                                    screen.resetPresetIds.remove(toDelete.id());
                                    if (screen.selectedIndex >= screen.presets.size()) {
                                        screen.selectedIndex = Math.max(0, screen.presets.size() - 1);
                                    }
                                    screen.activePresetSelectionChanged = true;
                                    screen.loadSelectedPresetState();
                                }
                                if (screen.getMinecraftInstance() != null && screen.getMinecraftInstance().gui != null) {
                                    screen.getMinecraftInstance().gui.setScreen(screen);
                                }
                            },
                            Component.literal("Delete Preset Confirmation"),
                            Component.literal("Are you sure you want to delete '" + toDelete.name() + "' (" + toDelete.id() + ")?"),
                            Component.literal("Delete"),
                            Component.literal("Cancel")
                    ));
                }
            }).tooltip(Tooltip.create(deleteTooltip))
                    .bounds(x3, actionBtnY, btn3W, 18).build();
            deleteBtn.active = canDelete;
            screen.addRenderableWidgetHelper(deleteBtn);
        }

        // Right Panel: Details
        if (!screen.presets.isEmpty() && selectedPreset != null) {
            int rightX = leftWidth + 8;
            int rightY = 46;
            int rightW = screen.width - rightX - 12;

            if (allPresetsLocked) {
                Component banner = Component.literal("Remote Server — Presets are read-only (select to activate)")
                        .withStyle(ChatFormatting.YELLOW);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            } else if (remoteAuthoritative && isServerOwned) {
                Component banner = Component.literal("Server Preset (read-only) — Click Copy to customize")
                        .withStyle(ChatFormatting.YELLOW);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            } else if (remoteAuthoritative) {
                boolean syncedToServer = PaveletServerState.canSyncPersonalPresetToServer();
                Component banner = syncedToServer
                        ? Component.literal("Personal Preset (editable — synced to server)").withStyle(ChatFormatting.GREEN)
                        : Component.literal("Personal Preset (editable — Visual Blueprint)").withStyle(ChatFormatting.AQUA);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            }

            // Name Row with native StringWidget Label
            Component nameLabelComp = Component.literal("Name:");
            int nameLabelW = screen.getFont().width(nameLabelComp) + 4;
            screen.addRenderable(new StringWidget(rightX, rightY + 3, screen.getFont().width(nameLabelComp), 12, nameLabelComp, screen.getFont()));
            screen.nameInput = new EditBox(screen.getFont(), rightX + nameLabelW, rightY, rightW - nameLabelW, 16, Component.literal("Preset Name"));
            screen.nameInput.setMaxLength(PresetValidator.MAX_NAME_LENGTH);
            screen.nameInput.setValue(screen.activeName);
            screen.nameInput.setEditable(!readOnlySelected);
            screen.nameInput.setResponder(val -> {
                if (!readOnlySelected) {
                    screen.activeName = val;
                    screen.activePresetEdited = true;
                }
            });
            screen.nameInput.setTooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Display name for this preset shown in game and in /pavelet preset commands.")));
            screen.addRenderableWidgetHelper(screen.nameInput);

            // Radius Slider & Jitter Slider
            rightY += 19;
            int halfRightW = (rightW - 6) / 2;

            var radiusSlider = new AbstractSliderButton(rightX, rightY, halfRightW, 17,
                    Component.literal("Radius: " + screen.activeRadius), (screen.activeRadius - 1) / 4.0) {
                @Override
                protected void updateMessage() {
                    this.setMessage(Component.literal("Radius: " + screen.activeRadius));
                }

                @Override
                protected void applyValue() {
                    if (!readOnlySelected) {
                        screen.activeRadius = 1 + (int) Math.round(this.value * 4.0);
                        screen.activePresetEdited = true;
                        screen.activeRadiusEdited = true;
                    }
                }
            };
            radiusSlider.setTooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Default road width in blocks when selecting this preset (1 to 5).")));
            radiusSlider.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(radiusSlider);

            var jitterSlider = new AbstractSliderButton(rightX + halfRightW + 6, rightY, halfRightW, 17,
                    Component.literal(String.format(Locale.ROOT, "Jitter: %.2f", screen.activeJitter)), screen.activeJitter) {
                @Override
                protected void updateMessage() {
                    this.setMessage(Component.literal(String.format(Locale.ROOT, "Jitter: %.2f", screen.activeJitter)));
                }

                @Override
                protected void applyValue() {
                    if (!readOnlySelected) {
                        screen.activeJitter = Math.round(this.value * 20.0) / 20.0;
                        screen.activePresetEdited = true;
                    }
                }
            };
            jitterSlider.setTooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Organic edge waviness and width variation (0.00 = straight, 1.00 = highly jagged).")));
            jitterSlider.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(jitterSlider);

            // Foliage, Terraform, & Replaceable Ground Toggles (3 compact buttons in 1 row; Ground gets extra width)
            rightY += 20;
            int gap = 4;
            int availRowW = rightW - 2 * gap;
            int foliageW = Math.max(48, (availRowW * 31) / 100);
            int steepW = Math.max(46, (availRowW * 28) / 100);
            int groundW = Math.max(54, availRowW - foliageW - steepW);

            Button foliageBtn = Button.builder(Component.literal("Foliage: " + (screen.activeClearFoliage ? "ON" : "OFF")), b -> {
                screen.activeClearFoliage = !screen.activeClearFoliage;
                screen.activePresetEdited = true;
                b.setMessage(Component.literal("Foliage: " + (screen.activeClearFoliage ? "ON" : "OFF")));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Automatically clear grass, flowers, double-tall plants, and snow layers above the path corridor.")))
                    .bounds(rightX, rightY, foliageW, 17).build();
            foliageBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(foliageBtn);

            Button terraformBtn = Button.builder(Component.literal("Steep: " + (screen.activeTerraform ? "ON" : "OFF")), b -> {
                screen.activeTerraform = !screen.activeTerraform;
                screen.activePresetEdited = true;
                b.setMessage(Component.literal("Steep: " + (screen.activeTerraform ? "ON" : "OFF")));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Allow paving across steep terrain slopes (Delta Y >= 2). Disable to skip steep cliffs.")))
                    .bounds(rightX + foliageW + gap, rightY, steepW, 17).build();
            terraformBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(terraformBtn);

            Button groundBtn = Button.builder(Component.literal("Ground: " + formatTagShortLabel(screen.activeReplaceableTag)), b -> {
                screen.activeReplaceableTag = cycleReplaceableTag(screen.activeReplaceableTag);
                screen.activePresetEdited = true;
                b.setMessage(Component.literal("Ground: " + formatTagShortLabel(screen.activeReplaceableTag)));
                b.setTooltip(Tooltip.create(formatGroundTooltip(screen.activeReplaceableTag)));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : formatGroundTooltip(screen.activeReplaceableTag)))
                    .bounds(rightX + foliageW + gap + steepW + gap, rightY, groundW, 17).build();
            groundBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(groundBtn);

            // Palette Header Section (Native StringWidget)
            rightY += 20;
            screen.addRenderable(new StringWidget(rightX, rightY, rightW, 11, Component.literal("Palette Blocks (ID, Weight, Zone):"), screen.getFont()));

            // Palette Blocks List
            int paletteStartY = rightY + 13;
            PaletteRowRenderer.renderPaletteRows(screen, rightX, paletteStartY, rightW, readOnlySelected, lockedFieldTooltip);

            // Bottom row of Right Panel: [+ Add Block] & [🔍 Pick]
            int addBlockY = screen.height - 48;
            int addBtnW = 44;
            int pickBtnW = 58;
            int addBoxW = Math.max(60, rightW - addBtnW - pickBtnW - 8);

            screen.newBlockInput = new EditBox(screen.getFont(), rightX, addBlockY, addBoxW, 16, Component.literal("New Block"));
            screen.newBlockInput.setHint(Component.literal("e.g. stone_bricks"));
            screen.newBlockInput.setEditable(!readOnlySelected);
            screen.newBlockInput.setResponder(val -> {
                String trimmed = val.trim();
                if (trimmed.isBlank()) {
                    screen.newBlockInput.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
                    return;
                }
                if (!trimmed.contains(":")) trimmed = "minecraft:" + trimmed;
                Identifier parsed = Identifier.tryParse(trimmed);
                boolean valid = parsed != null && BlockPickerHelper.isAllowedPaletteBlock(parsed);
                screen.newBlockInput.setTextColor(valid ? EditBox.DEFAULT_TEXT_COLOR : 0xFFFF5555);
            });
            screen.newBlockInput.setTooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal("Enter a valid placeable block identifier to add to this palette.")));
            screen.addRenderableWidgetHelper(screen.newBlockInput);

            boolean atMaxPalette = screen.activePalette.size() >= PresetValidator.MAX_PALETTE_ENTRIES;
            Button addBtn = Button.builder(Component.literal("+ Add"), b -> {
                if (screen.activePalette.size() >= PresetValidator.MAX_PALETTE_ENTRIES) {
                    return;
                }
                String val = (screen.newBlockInput != null) ? screen.newBlockInput.getValue().trim() : "";
                if (!val.isBlank()) {
                    if (!val.contains(":")) val = "minecraft:" + val;
                    Identifier parsed = Identifier.tryParse(val);
                    if (parsed != null && BlockPickerHelper.isAllowedPaletteBlock(parsed)) {
                        screen.activePalette.add(new PaletteEntry(parsed, 25.0, PlacementZone.EDGE));
                        screen.activePresetEdited = true;
                        screen.refreshScreen();
                    } else if (screen.getMinecraftInstance() != null) {
                        screen.newBlockInput.setTextColor(0xFFFF5555);
                        screen.getMinecraftInstance().getSoundManager().play(
                                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), 0.5F));
                    }
                }
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal(atMaxPalette
                            ? "Maximum of " + PresetValidator.MAX_PALETTE_ENTRIES + " palette entries reached."
                            : "Add the specified valid block into this preset's palette.")))
                    .bounds(rightX + addBoxW + 3, addBlockY, addBtnW, 16).build();
            addBtn.active = !readOnlySelected && !atMaxPalette;
            screen.addRenderableWidgetHelper(addBtn);

            Button pickBtn = Button.builder(Component.literal("🔍 Pick"), b -> {
                if (screen.activePalette.size() >= PresetValidator.MAX_PALETTE_ENTRIES) {
                    return;
                }
                if (screen.getMinecraftInstance() != null && screen.getMinecraftInstance().gui != null) {
                    screen.getMinecraftInstance().gui.setScreen(new BlockPickerScreen(screen, pickedId -> {
                        if (screen.activePalette.size() < PresetValidator.MAX_PALETTE_ENTRIES) {
                            screen.activePalette.add(new PaletteEntry(pickedId, 25.0, PlacementZone.EDGE));
                            screen.activePresetEdited = true;
                            screen.refreshScreen();
                        }
                    }));
                }
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.literal(atMaxPalette
                            ? "Maximum of " + PresetValidator.MAX_PALETTE_ENTRIES + " palette entries reached."
                            : "Browse and pick a block visually from modal to add to palette.")))
                    .bounds(rightX + addBoxW + addBtnW + 6, addBlockY, pickBtnW, 16).build();
            pickBtn.active = !readOnlySelected && !atMaxPalette;
            screen.addRenderableWidgetHelper(pickBtn);
        }
    }
}

