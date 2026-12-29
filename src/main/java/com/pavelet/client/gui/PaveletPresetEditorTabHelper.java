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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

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

    private static Component remotePresetLockedTooltip() {
        return Component.translatableWithFallback(
                "pavelet.gui.presets.remote_locked_tooltip",
                "Managed by the remote server (read-only in multiplayer). You can still select presets to activate."
        );
    }

    private static Component serverPresetCopyTooltip() {
        return Component.translatableWithFallback(
                "pavelet.gui.presets.server_copy_tooltip",
                "Server preset (read-only). Click Copy to create an editable personal copy."
        );
    }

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

    private static Component formatLocalizedTagLabel(String tag) {
        String clean = (tag == null || tag.isBlank()) ? "#pavelet:natural_terrains" : tag.trim();
        return switch (clean) {
            case "#pavelet:natural_terrains" -> Component.translatableWithFallback("pavelet.gui.presets.ground.natural", "Natural");
            case "#pavelet:whitelisted_soils", "#c:soils" -> Component.translatableWithFallback("pavelet.gui.presets.ground.soils", "Soils");
            case "#c:stones" -> Component.translatableWithFallback("pavelet.gui.presets.ground.stones", "Stones");
            case "#c:sands" -> Component.translatableWithFallback("pavelet.gui.presets.ground.sands", "Sands");
            case "#c:gravels" -> Component.translatableWithFallback("pavelet.gui.presets.ground.gravels", "Gravels");
            default -> Component.literal(formatTagShortLabel(clean));
        };
    }

    private static Component formatGroundButtonLabel(String tag) {
        return Component.translatableWithFallback(
                "pavelet.gui.presets.ground_label",
                "Ground: %s",
                formatLocalizedTagLabel(tag)
        );
    }

    public static Component formatGroundTooltip(String tag) {
        String clean = (tag == null || tag.isBlank()) ? "#pavelet:natural_terrains" : tag.trim();
        return switch (clean) {
            case "#pavelet:natural_terrains" -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.natural.tooltip",
                    "Replaceable ground: Natural (%s)\nAll natural Overworld, Nether & End terrain (protects farmland & crafted stone/brick structures).\nClick to cycle.",
                    clean);
            case "#pavelet:whitelisted_soils", "#c:soils" -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.soils.tooltip",
                    "Replaceable ground: Soils (%s)\nGrass, dirt, coarse/rooted dirt, podzol, mycelium, mud, dirt path & moss (protects farmland).\nClick to cycle.",
                    clean);
            case "#c:stones" -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.stones.tooltip",
                    "Replaceable ground: Stones (%s)\nNatural uncut stones only (stone, deepslate, andesite, diorite, granite, tuff).\nClick to cycle.",
                    clean);
            case "#c:sands" -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.sands.tooltip",
                    "Replaceable ground: Sands (%s)\nSand, red sand, and suspicious sand.\nClick to cycle.",
                    clean);
            case "#c:gravels" -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.gravels.tooltip",
                    "Replaceable ground: Gravels (%s)\nGravel and suspicious gravel.\nClick to cycle.",
                    clean);
            default -> Component.translatableWithFallback(
                    "pavelet.gui.presets.ground.custom.tooltip",
                    "Replaceable ground: %s\nClick to cycle.",
                    clean);
        };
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

            Component originSuffix = remoteAuthoritative
                    ? (isPersonalEntry
                            ? Component.translatableWithFallback("pavelet.gui.presets.origin.personal", " [Personal]")
                            : Component.translatableWithFallback("pavelet.gui.presets.origin.server", " [Server]"))
                    : Component.empty();
            screen.addRenderableWidgetHelper(Button.builder(Component.literal(title), b -> {
                screen.commitCurrentDraftToMemory();
                screen.selectedIndex = index;
                screen.activePresetSelectionChanged = true;
                screen.loadSelectedPresetState();
                screen.refreshScreen();
            }).tooltip(Tooltip.create(Component.translatableWithFallback(
                    "pavelet.gui.presets.select_tooltip",
                    "Select preset: %s (%s)%s",
                    displayName, p.id().toString(), originSuffix)))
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
            }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.presets.prev_page", "Previous presets page")))
                    .bounds(8, btnY + 2, navBtnW, 16).build());

            screen.addRenderableWidgetHelper(Button.builder(Component.literal("▼"), b -> {
                if (screen.presetPageOffset < screen.presets.size() - maxVisiblePresets) {
                    screen.presetPageOffset++;
                    screen.refreshScreen();
                }
            }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.presets.next_page", "Next presets page")))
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

        Button newBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.presets.btn.new", "+ New"), b -> {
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
        }).tooltip(Tooltip.create(!canCreatePersonal ? remotePresetLockedTooltip()
                : (remoteAuthoritative
                        ? Component.translatableWithFallback("pavelet.gui.presets.btn.new.tooltip_personal", "Create a new personal custom path preset (saved locally & synced on Save & Apply).")
                        : Component.translatableWithFallback("pavelet.gui.presets.btn.new.tooltip", "Create a new custom path preset (saved on Save & Apply)."))))
                .bounds(x1, actionBtnY, leftBtnW, 18).build();
        newBtn.active = canCreatePersonal;
        screen.addRenderableWidgetHelper(newBtn);

        Button copyBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.presets.btn.copy", "Copy"), b -> {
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
        }).tooltip(Tooltip.create(!canCreatePersonal ? remotePresetLockedTooltip()
                : (remoteAuthoritative
                        ? Component.translatableWithFallback("pavelet.gui.presets.btn.copy.tooltip_personal", "Duplicate the selected preset into an editable personal preset.")
                        : Component.translatableWithFallback("pavelet.gui.presets.btn.copy.tooltip", "Duplicate the selected preset into a new custom preset."))))
                .bounds(x2, actionBtnY, leftBtnW, 18).build();
        copyBtn.active = canCreatePersonal && !screen.presets.isEmpty();
        screen.addRenderableWidgetHelper(copyBtn);

        PathPreset selectedPreset = (!screen.presets.isEmpty() && screen.selectedIndex >= 0 && screen.selectedIndex < screen.presets.size())
                ? screen.presets.get(screen.selectedIndex) : null;
        boolean isBuiltin = selectedPreset != null && PathPresetManager.isBuiltinPreset(selectedPreset.id());
        boolean isDatapack = selectedPreset != null && PathPresetManager.isDatapackPreset(selectedPreset.id());
        boolean isServerOwned = remoteAuthoritative && selectedPreset != null && PathPresetManager.isServerPreset(selectedPreset.id());
        Component lockedFieldTooltip = allPresetsLocked ? remotePresetLockedTooltip() : serverPresetCopyTooltip();

        if (isBuiltin) {
            Button resetBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.presets.btn.reset", "Reset"), b -> {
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
                            Component.translatableWithFallback("pavelet.gui.presets.reset_confirm.title", "Reset Built-in Preset"),
                            Component.translatableWithFallback("pavelet.gui.presets.reset_confirm.body", "Restore '%s' (%s) to its default settings?", displayName, selectedPreset.id().toString()),
                            Component.translatableWithFallback("pavelet.gui.presets.btn.reset", "Reset"),
                            Component.translatableWithFallback("pavelet.gui.btn.cancel", "Cancel")
                    ));
                }
            }).tooltip(Tooltip.create(remoteAuthoritative ? lockedFieldTooltip
                    : Component.translatableWithFallback("pavelet.gui.presets.btn.reset.tooltip", "Built-in preset cannot be deleted. Click to restore its default JAR configuration.")))
                    .bounds(x3, actionBtnY, btn3W, 18).build();
            resetBtn.active = !remoteAuthoritative;
            screen.addRenderableWidgetHelper(resetBtn);
        } else {
            Component deleteLabel = btn3W < 34
                    ? Component.translatableWithFallback("pavelet.gui.presets.btn.del_short", "Del")
                    : Component.translatableWithFallback("pavelet.gui.presets.btn.delete", "Delete");
            boolean canDelete = !readOnlySelected && !isServerOwned && !isDatapack && screen.presets.size() > 1 && selectedPreset != null;
            Component deleteTooltip;
            if (allPresetsLocked) {
                deleteTooltip = remotePresetLockedTooltip();
            } else if (isServerOwned) {
                deleteTooltip = serverPresetCopyTooltip();
            } else if (isDatapack) {
                deleteTooltip = Component.translatableWithFallback("pavelet.gui.presets.btn.delete.tooltip_datapack", "Datapack preset cannot be deleted in-game. Click Copy to customize a local copy.");
            } else if (screen.presets.size() <= 1) {
                deleteTooltip = Component.translatableWithFallback("pavelet.gui.presets.btn.delete.tooltip_last", "Cannot delete the last remaining preset.");
            } else {
                deleteTooltip = Component.translatableWithFallback("pavelet.gui.presets.btn.delete.tooltip", "Delete this custom preset (applied on Save & Apply).");
            }
            Button deleteBtn = Button.builder(deleteLabel, b -> {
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
                            Component.translatableWithFallback("pavelet.gui.presets.delete_confirm.title", "Delete Preset Confirmation"),
                            Component.translatableWithFallback("pavelet.gui.presets.delete_confirm.body", "Are you sure you want to delete '%s' (%s)?", toDelete.name(), toDelete.id().toString()),
                            Component.translatableWithFallback("pavelet.gui.presets.btn.delete", "Delete"),
                            Component.translatableWithFallback("pavelet.gui.btn.cancel", "Cancel")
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
                Component banner = Component.translatableWithFallback(
                        "pavelet.gui.presets.banner.remote_locked",
                        "Remote Server: Presets are read-only (select to activate)"
                ).withStyle(ChatFormatting.YELLOW);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            } else if (remoteAuthoritative && isServerOwned) {
                Component banner = Component.translatableWithFallback(
                        "pavelet.gui.presets.banner.server_copy",
                        "Server Preset (read-only): Click Copy to customize"
                ).withStyle(ChatFormatting.YELLOW);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            } else if (remoteAuthoritative) {
                boolean syncedToServer = PaveletServerState.canSyncPersonalPresetToServer();
                Component banner = syncedToServer
                        ? Component.translatableWithFallback(
                                "pavelet.gui.presets.banner.personal_synced",
                                "Personal Preset (editable, synced to server)"
                        ).withStyle(ChatFormatting.GREEN)
                        : Component.translatableWithFallback(
                                "pavelet.gui.presets.banner.personal_blueprint",
                                "Personal Preset (editable, Visual Blueprint)"
                        ).withStyle(ChatFormatting.AQUA);
                screen.addRenderable(new StringWidget(rightX, rightY - 2, rightW, 11, banner, screen.getFont()));
                rightY += 12;
            }

            // Name Row with native StringWidget Label
            Component nameLabelComp = Component.translatableWithFallback("pavelet.gui.presets.name_label", "Name:");
            int nameLabelW = screen.getFont().width(nameLabelComp) + 4;
            screen.addRenderable(new StringWidget(rightX, rightY + 3, screen.getFont().width(nameLabelComp), 12, nameLabelComp, screen.getFont()));
            screen.nameInput = new EditBox(screen.getFont(), rightX + nameLabelW, rightY, rightW - nameLabelW, 16,
                    Component.translatableWithFallback("pavelet.gui.presets.name_placeholder", "Preset Name"));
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
                    : Component.translatableWithFallback("pavelet.gui.presets.name.tooltip", "Display name for this preset shown in game and in /pavelet preset commands.")));
            screen.addRenderableWidgetHelper(screen.nameInput);

            // Radius Slider & Jitter Slider
            rightY += 19;
            int halfRightW = (rightW - 6) / 2;

            var radiusSlider = new AbstractSliderButton(rightX, rightY, halfRightW, 17,
                    Component.translatableWithFallback("pavelet.gui.presets.radius_label", "Radius: %s", screen.activeRadius),
                    (screen.activeRadius - 1) / 4.0) {
                @Override
                protected void updateMessage() {
                    this.setMessage(Component.translatableWithFallback("pavelet.gui.presets.radius_label", "Radius: %s", screen.activeRadius));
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
                    : Component.translatableWithFallback("pavelet.gui.presets.radius.tooltip", "Default road width in blocks when selecting this preset (1 to 5).")));
            radiusSlider.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(radiusSlider);

            var jitterSlider = new AbstractSliderButton(rightX + halfRightW + 6, rightY, halfRightW, 17,
                    Component.translatableWithFallback("pavelet.gui.presets.jitter_label", "Jitter: %s", String.format(Locale.ROOT, "%.2f", screen.activeJitter)),
                    screen.activeJitter) {
                @Override
                protected void updateMessage() {
                    this.setMessage(Component.translatableWithFallback("pavelet.gui.presets.jitter_label", "Jitter: %s", String.format(Locale.ROOT, "%.2f", screen.activeJitter)));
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
                    : Component.translatableWithFallback("pavelet.gui.presets.jitter.tooltip", "Organic edge waviness and width variation (0.00 = straight, 1.00 = highly jagged).")));
            jitterSlider.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(jitterSlider);

            // Foliage, Terraform, & Replaceable Ground Toggles (3 compact buttons in 1 row; Ground gets extra width)
            rightY += 20;
            int gap = 4;
            int availRowW = rightW - 2 * gap;
            int foliageW = Math.max(48, (availRowW * 31) / 100);
            int steepW = Math.max(46, (availRowW * 28) / 100);
            int groundW = Math.max(54, availRowW - foliageW - steepW);

            Button foliageBtn = Button.builder(
                    Component.translatableWithFallback("pavelet.gui.presets.foliage_label", "Foliage: %s", screen.activeClearFoliage ? "ON" : "OFF"), b -> {
                screen.activeClearFoliage = !screen.activeClearFoliage;
                screen.activePresetEdited = true;
                b.setMessage(Component.translatableWithFallback("pavelet.gui.presets.foliage_label", "Foliage: %s", screen.activeClearFoliage ? "ON" : "OFF"));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.translatableWithFallback("pavelet.gui.presets.foliage.tooltip", "Automatically clear grass, flowers, double-tall plants, and snow layers above the path corridor.")))
                    .bounds(rightX, rightY, foliageW, 17).build();
            foliageBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(foliageBtn);

            Button terraformBtn = Button.builder(
                    Component.translatableWithFallback("pavelet.gui.presets.steep_label", "Steep: %s", screen.activeTerraform ? "ON" : "OFF"), b -> {
                screen.activeTerraform = !screen.activeTerraform;
                screen.activePresetEdited = true;
                b.setMessage(Component.translatableWithFallback("pavelet.gui.presets.steep_label", "Steep: %s", screen.activeTerraform ? "ON" : "OFF"));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : Component.translatableWithFallback("pavelet.gui.presets.steep.tooltip", "Allow paving across steep terrain slopes (Delta Y >= 2). Disable to skip steep cliffs.")))
                    .bounds(rightX + foliageW + gap, rightY, steepW, 17).build();
            terraformBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(terraformBtn);

            Button groundBtn = Button.builder(formatGroundButtonLabel(screen.activeReplaceableTag), b -> {
                screen.activeReplaceableTag = cycleReplaceableTag(screen.activeReplaceableTag);
                screen.activePresetEdited = true;
                b.setMessage(formatGroundButtonLabel(screen.activeReplaceableTag));
                b.setTooltip(Tooltip.create(formatGroundTooltip(screen.activeReplaceableTag)));
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : formatGroundTooltip(screen.activeReplaceableTag)))
                    .bounds(rightX + foliageW + gap + steepW + gap, rightY, groundW, 17).build();
            groundBtn.active = !readOnlySelected;
            screen.addRenderableWidgetHelper(groundBtn);

            // Palette Header Section (Native StringWidget)
            rightY += 20;
            screen.addRenderable(new StringWidget(rightX, rightY, rightW, 11,
                    Component.translatableWithFallback("pavelet.gui.presets.palette_header", "Palette Blocks (ID, Weight, Zone):"), screen.getFont()));

            // Palette Blocks List
            int paletteStartY = rightY + 13;
            PaletteRowRenderer.renderPaletteRows(screen, rightX, paletteStartY, rightW, readOnlySelected, lockedFieldTooltip);

            // Bottom row of Right Panel: [+ Add Block] & [🔍 Pick]
            int addBlockY = screen.height - 48;
            int addBtnW = 44;
            int pickBtnW = 58;
            int addBoxW = Math.max(60, rightW - addBtnW - pickBtnW - 8);

            screen.newBlockInput = new EditBox(screen.getFont(), rightX, addBlockY, addBoxW, 16,
                    Component.translatableWithFallback("pavelet.gui.presets.new_block_placeholder", "New Block"));
            screen.newBlockInput.setHint(Component.translatableWithFallback("pavelet.gui.presets.new_block_hint", "e.g. stone_bricks"));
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
                    : Component.translatableWithFallback("pavelet.gui.presets.new_block.tooltip", "Enter a valid placeable block identifier to add to this palette.")));
            screen.addRenderableWidgetHelper(screen.newBlockInput);

            boolean atMaxPalette = screen.activePalette.size() >= PresetValidator.MAX_PALETTE_ENTRIES;
            Button addBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.presets.btn.add", "+ Add"), b -> {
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
                                SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.5F));
                    }
                }
            }).tooltip(Tooltip.create(readOnlySelected ? lockedFieldTooltip
                    : (atMaxPalette
                            ? Component.translatableWithFallback("pavelet.gui.presets.btn.max_palette", "Maximum of %s palette entries reached.", PresetValidator.MAX_PALETTE_ENTRIES)
                            : Component.translatableWithFallback("pavelet.gui.presets.btn.add.tooltip", "Add the specified valid block into this preset's palette."))))
                    .bounds(rightX + addBoxW + 3, addBlockY, addBtnW, 16).build();
            addBtn.active = !readOnlySelected && !atMaxPalette;
            screen.addRenderableWidgetHelper(addBtn);

            Button pickBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.presets.btn.pick", "🔍 Pick"), b -> {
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
                    : (atMaxPalette
                            ? Component.translatableWithFallback("pavelet.gui.presets.btn.max_palette", "Maximum of %s palette entries reached.", PresetValidator.MAX_PALETTE_ENTRIES)
                            : Component.translatableWithFallback("pavelet.gui.presets.btn.pick.tooltip", "Browse and pick a block visually from modal to add to palette."))))
                    .bounds(rightX + addBoxW + addBtnW + 6, addBlockY, pickBtnW, 16).build();
            pickBtn.active = !readOnlySelected && !atMaxPalette;
            screen.addRenderableWidgetHelper(pickBtn);
        }
    }
}

