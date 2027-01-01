package com.pavelet.client.gui;

import com.pavelet.compat.ClientCompat;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PlacementZone;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Renders interactive rows for palette entries in {@link PaveletPresetScreen}.
 */
public final class PaletteRowRenderer {

    public static final int PALETTE_START_Y = 124;

    /**
     * Associates a palette row index with its picker button so 3D block icons can be extracted
     * in a dedicated post-widget stratum above 9-slice button sprites.
     */
    public record PaletteIconSlot(int paletteIndex, Button button) {}

    private PaletteRowRenderer() {}

    public static void renderPaletteRows(PaveletPresetScreen screen, int rightX, int startY, int rightW) {
        renderPaletteRows(screen, rightX, startY, rightW, false, null);
    }

    public static void renderPaletteRows(PaveletPresetScreen screen, int rightX, int startY, int rightW, boolean readOnly) {
        renderPaletteRows(screen, rightX, startY, rightW, readOnly, null);
    }

    public static void renderPaletteRows(
            PaveletPresetScreen screen,
            int rightX,
            int startY,
            int rightW,
            boolean readOnly,
            Component lockedTooltip
    ) {
        screen.paletteIconSlots.clear();
        int palY = startY;
        int maxPalRows = Math.max(1, (screen.height - palY - (screen.activePalette.size() > 1 ? 68 : 48)) / 18);
        List<Runnable> refreshWeightTooltips = new ArrayList<>();

        if (screen.palettePageOffset > Math.max(0, screen.activePalette.size() - maxPalRows)) {
            screen.palettePageOffset = Math.max(0, screen.activePalette.size() - maxPalRows);
        }
        if (screen.palettePageOffset < 0) {
            screen.palettePageOffset = 0;
        }

        for (int i = 0; i < maxPalRows && (i + screen.palettePageOffset) < screen.activePalette.size(); i++) {
            final int pIndex = i + screen.palettePageOffset;
            PaletteEntry entry = screen.activePalette.get(pIndex);

            int pickBtnW = 18;
            int blockBoxW = Math.max(50, rightW - 170);
            int weightW = Math.max(38, Math.min(50, rightW / 5));
            int zoneW = Math.max(38, Math.min(48, rightW / 6));

            // Block ID Box
            EditBox blockBox = new EditBox(screen.getFont(), rightX, palY, blockBoxW, 16,
                    Component.translatableWithFallback("pavelet.gui.palette.block_id.label", "Block ID"));
            blockBox.setValue(entry.blockId().toString());
            blockBox.setEditable(!readOnly);
            blockBox.setTooltip(Tooltip.create((readOnly && lockedTooltip != null)
                    ? lockedTooltip
                    : Component.translatableWithFallback("pavelet.gui.palette.block_id.tooltip", "Valid placeable block identifier (e.g. minecraft:dirt_path).")));
            blockBox.setResponder(val -> {
                if (readOnly) {
                    return;
                }
                String trimmed = val.trim();
                if (!trimmed.contains(":")) {
                    trimmed = "minecraft:" + trimmed;
                }
                Identifier parsed = Identifier.tryParse(trimmed);
                if (parsed != null && BlockPickerHelper.isAllowedPaletteBlock(parsed) && pIndex < screen.activePalette.size()) {
                    blockBox.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
                    PaletteEntry old = screen.activePalette.get(pIndex);
                    if (!parsed.equals(old.blockId())) {
                        screen.activePalette.set(pIndex, new PaletteEntry(parsed, old.weight(), old.zone()));
                        screen.activePresetEdited = true;
                    }
                } else {
                    blockBox.setTextColor(0xFFFF5555);
                }
            });
            screen.addRenderableWidgetHelper(blockBox);

            // Pick Block Modal Button (sprite rendered in widget stratum; 3D block icon rendered in post-widget stratum)
            var pickBtn = new Button(
                    rightX + blockBoxW + 3, palY, pickBtnW, 16,
                    Component.literal("🔍"),
                    b -> {
                        if (!readOnly && screen.getMinecraftInstance() != null) {
                            ClientCompat.setScreen(screen.getMinecraftInstance(), new BlockPickerScreen(screen, pickedId -> {
                                if (pIndex < screen.activePalette.size()) {
                                    PaletteEntry old = screen.activePalette.get(pIndex);
                                    screen.activePalette.set(pIndex, new PaletteEntry(pickedId, old.weight(), old.zone()));
                                    screen.activePresetEdited = true;
                                    screen.refreshScreen();
                                }
                            }));
                        }
                    },
                    msgSupplier -> msgSupplier.get()
            ) {
                @Override
                //? if >=26.4 {
                protected void extractContents(GuiGraphicsExtractor extractor) {
                //?} else {
                /*protected void extractContents(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
                *///?}
                    this.extractDefaultSprite(extractor);
                    ItemStack stack = resolveRowIconStack(screen.activePalette, pIndex);
                    if (stack.isEmpty()) {
                        this.extractDefaultLabel(extractor.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
                    }
                }
            };
            pickBtn.active = !readOnly;
            pickBtn.setTooltip(Tooltip.create((readOnly && lockedTooltip != null)
                    ? lockedTooltip
                    : Component.translatableWithFallback("pavelet.gui.palette.pick.tooltip", "Browse and pick a block visually from modal")));
            screen.addRenderableWidgetHelper(pickBtn);
            screen.paletteIconSlots.add(new PaletteIconSlot(pIndex, pickBtn));

            // Weight Slider
            var wSlider = new AbstractSliderButton(rightX + blockBoxW + pickBtnW + 6, palY, weightW, 16,
                    Component.literal(String.format(Locale.ROOT, "W:%.0f", entry.weight())), (entry.weight() - 1.0) / 99.0) {
                @Override
                protected void updateMessage() {
                    if (pIndex < screen.activePalette.size()) {
                        this.setMessage(Component.literal(String.format(Locale.ROOT, "W:%.0f", screen.activePalette.get(pIndex).weight())));
                    }
                }

                @Override
                protected void applyValue() {
                    if (!readOnly && pIndex < screen.activePalette.size()) {
                        double newW = Math.max(1.0, Math.round(1.0 + this.value * 99.0));
                        PaletteEntry old = screen.activePalette.get(pIndex);
                        screen.activePalette.set(pIndex, new PaletteEntry(old.blockId(), newW, old.zone()));
                        screen.activePresetEdited = true;
                        refreshWeightTooltips.forEach(Runnable::run);
                    }
                }
            };
            wSlider.active = !readOnly;
            wSlider.setTooltip(Tooltip.create((readOnly && lockedTooltip != null)
                    ? lockedTooltip
                    : formatWeightTooltip(screen.activePalette, pIndex)));
            if (!readOnly) {
                refreshWeightTooltips.add(() -> wSlider.setTooltip(Tooltip.create(formatWeightTooltip(screen.activePalette, pIndex))));
            }
            screen.addRenderableWidgetHelper(wSlider);

            // Zone Cycle Button
            Button zoneBtn = Button.builder(Component.literal(entry.zone().name()), b -> {
                if (!readOnly && pIndex < screen.activePalette.size()) {
                    PaletteEntry old = screen.activePalette.get(pIndex);
                    PlacementZone nextZone = switch (old.zone()) {
                        case CORE -> PlacementZone.EDGE;
                        case EDGE -> PlacementZone.BORDER;
                        case BORDER -> PlacementZone.ANY;
                        case ANY -> PlacementZone.CORE;
                    };
                    screen.activePalette.set(pIndex, new PaletteEntry(old.blockId(), old.weight(), nextZone));
                    screen.activePresetEdited = true;
                    b.setMessage(Component.literal(nextZone.name()));
                    refreshWeightTooltips.forEach(Runnable::run);
                }
            }).tooltip(Tooltip.create((readOnly && lockedTooltip != null)
                    ? lockedTooltip
                    : Component.translatableWithFallback("pavelet.gui.palette.zone.tooltip", "Placement Zone: CORE (center road), EDGE (shoulders), BORDER (outer edge), or ANY (everywhere). Click to cycle.")))
                    .bounds(rightX + blockBoxW + pickBtnW + weightW + 9, palY, zoneW, 16).build();
            zoneBtn.active = !readOnly;
            screen.addRenderableWidgetHelper(zoneBtn);

            // Remove Block (X)
            if (screen.activePalette.size() > 1 && !readOnly) {
                screen.addRenderableWidgetHelper(Button.builder(Component.literal("X"), b -> {
                    if (screen.activePalette.size() > 1 && pIndex < screen.activePalette.size()) {
                        screen.activePalette.remove(pIndex);
                        screen.activePresetEdited = true;
                        screen.refreshScreen();
                    }
                }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.palette.remove.tooltip", "Remove this block from the palette.")))
                        .bounds(rightX + blockBoxW + pickBtnW + weightW + zoneW + 12, palY, 18, 16).build());
            }

            palY += 18;
        }

        if (screen.activePalette.size() > maxPalRows) {
            screen.addRenderableWidgetHelper(Button.builder(Component.literal("▲"), b -> {
                if (screen.palettePageOffset > 0) {
                    screen.palettePageOffset--;
                    screen.refreshScreen();
                }
            }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.palette.prev_page", "Previous palette rows page")))
                    .bounds(rightX, palY + 2, 28, 16).build());

            screen.addRenderableWidgetHelper(Button.builder(Component.literal("▼"), b -> {
                if (screen.palettePageOffset < screen.activePalette.size() - maxPalRows) {
                    screen.palettePageOffset++;
                    screen.refreshScreen();
                }
            }).tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.palette.next_page", "Next palette rows page")))
                    .bounds(rightX + 32, palY + 2, 28, 16).build());
        }
    }

    /**
     * Computes a human-readable tooltip showing the entry's weight and its approximate effective
     * share within its target placement zone using {@link PlacementZone#weightMultiplier(double)}.
     */
    public static Component formatWeightTooltip(List<PaletteEntry> palette, int index) {
        if (palette == null || index < 0 || index >= palette.size()) {
            return Component.translatableWithFallback("pavelet.gui.palette.weight.fallback", "Relative spawn weight/frequency for this block (1 to 100).");
        }
        PaletteEntry target = palette.get(index);
        if (target == null) {
            return Component.translatableWithFallback("pavelet.gui.palette.weight.fallback", "Relative spawn weight/frequency for this block (1 to 100).");
        }
        String weightStr = String.format(Locale.ROOT, "%.0f", target.weight());
        String shareStr = String.format(Locale.ROOT, "%.0f", computeZoneEffectiveSharePercent(palette, index));
        if (target.zone() == PlacementZone.ANY) {
            return Component.translatableWithFallback(
                    "pavelet.gui.palette.weight.any",
                    "Weight: %s (~%s%% overall across all zones). Drag to adjust (1 to 100).",
                    weightStr, shareStr
            );
        }
        return Component.translatableWithFallback(
                "pavelet.gui.palette.weight.zone",
                "Weight: %s (~%s%% share in %s zone). Drag to adjust (1 to 100).",
                weightStr, shareStr, target.zone().name()
        );
    }

    /**
     * Computes the approximate effective selection percentage [0, 100] of palette[index]
     * at its zone's peak radial band (CORE=0.20, EDGE=0.68, BORDER=0.92; overall raw share for ANY).
     */
    public static double computeZoneEffectiveSharePercent(List<PaletteEntry> palette, int index) {
        if (palette == null || index < 0 || index >= palette.size()) {
            return 0.0;
        }
        PaletteEntry target = palette.get(index);
        if (target == null || target.weight() <= 0.0) {
            return 0.0;
        }
        if (target.zone() == PlacementZone.ANY) {
            double totalRaw = 0.0;
            for (PaletteEntry e : palette) {
                if (e != null && e.weight() > 0.0) {
                    totalRaw += e.weight();
                }
            }
            return totalRaw > 0.0 ? (target.weight() / totalRaw) * 100.0 : 0.0;
        }
        double probeDist = switch (target.zone()) {
            case CORE -> 0.20;
            case EDGE -> 0.68;
            case BORDER -> 0.92;
            case ANY -> 0.50;
        };
        double targetEff = target.weight() * target.zone().weightMultiplier(probeDist);
        double totalEff = 0.0;
        for (PaletteEntry e : palette) {
            if (e != null && e.weight() > 0.0 && e.zone().matches(probeDist)) {
                totalEff += e.weight() * e.zone().weightMultiplier(probeDist);
            }
        }
        return totalEff > 0.0 ? (targetEff / totalEff) * 100.0 : 0.0;
    }

    /**
     * Resolves the live {@link ItemStack} for a palette row index so manual text edits in the Block ID
     * box immediately reflect in the row's 3D icon without waiting for a full widget rebuild.
     */
    public static ItemStack resolveRowIconStack(List<PaletteEntry> palette, int paletteIndex) {
        if (palette == null || paletteIndex < 0 || paletteIndex >= palette.size()) {
            return ItemStack.EMPTY;
        }
        PaletteEntry entry = palette.get(paletteIndex);
        if (entry == null || entry.blockId() == null) {
            return ItemStack.EMPTY;
        }
        return BlockPickerScreen.getStackForBlock(entry.blockId());
    }

    /**
     * Extracts all visible palette row 3D block icons in a dedicated post-widget stratum so
     * 9-slice button sprites and GUI batching mods never occlude them.
     */
    public static void renderPaletteIcons(PaveletPresetScreen screen, GuiGraphicsExtractor extractor) {
        if (screen == null || extractor == null || screen.paletteIconSlots.isEmpty()) {
            return;
        }
        for (PaletteIconSlot slot : screen.paletteIconSlots) {
            Button btn = slot.button();
            if (!ClientCompat.isWidgetVisible(btn)) {
                continue;
            }
            ItemStack stack = resolveRowIconStack(screen.activePalette, slot.paletteIndex());
            if (!stack.isEmpty()) {
                extractor.fakeItem(stack, btn.getX() + 1, btn.getY());
            }
        }
    }
}

