package com.pavelet.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 100% Native Minecraft modal screen for browsing, searching, and visually picking
 * blocks for Pavelet path palettes and presets with live 3D item icons.
 */
public class BlockPickerScreen extends Screen {

    public static final int COLS = 9;
    public static final int ROWS = 4;
    public static final int PAGE_SIZE = COLS * ROWS; // 36 items (safely fits inside GuiRenderer texture atlas)
    public static final int SLOT_SIZE = 20;
    public static final int SPACING = 2;

    private final Screen parent;
    private final Consumer<Identifier> onSelectBlock;
    private final List<Identifier> allBlocks;
    private final List<Button> slotButtons = new ArrayList<>();

    private List<Identifier> cachedFilteredBlocks;
    private String searchQuery = "";
    private int currentPage = 0;

    private EditBox searchBox;
    private Button prevBtn;
    private Button nextBtn;

    public BlockPickerScreen(Screen parent, Consumer<Identifier> onSelectBlock) {
        super(Component.translatableWithFallback("pavelet.gui.picker.title", "Select Palette Block"));
        this.parent = parent;
        this.onSelectBlock = onSelectBlock;
        this.allBlocks = getAllAvailableBlocks();
        this.cachedFilteredBlocks = this.allBlocks;
    }

    private int getCardHeight() {
        return 188;
    }

    private int getCardWidth() {
        int gridW = COLS * SLOT_SIZE + (COLS - 1) * SPACING;
        return Math.min(this.width - 16, gridW + 24);
    }

    private int getCardTop() {
        return Math.max(6, (this.height - getCardHeight()) / 2);
    }

    private int getGridStartX() {
        int gridW = COLS * SLOT_SIZE + (COLS - 1) * SPACING;
        return (this.width - gridW) / 2;
    }

    private int getGridStartY() {
        return getCardTop() + 44;
    }

    @Override
    protected void init() {
        super.init();
        this.clearWidgets();
        this.slotButtons.clear();

        int gridW = COLS * SLOT_SIZE + (COLS - 1) * SPACING;
        int startX = getGridStartX();
        int cardTop = getCardTop();

        // Real-time Search Box (aligned with 9-column slot grid)
        int searchY = cardTop + 22;
        this.searchBox = new EditBox(this.font, startX, searchY, gridW, 16,
                Component.translatableWithFallback("pavelet.gui.picker.search", "Search"));
        this.searchBox.setHint(Component.translatableWithFallback("pavelet.gui.picker.search_hint", "Search blocks (e.g. stone, path)..."));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(val -> {
            this.searchQuery = val;
            this.currentPage = 0;
            refreshGrid();
        });
        this.addRenderableWidget(this.searchBox);
        this.setFocused(this.searchBox);

        // Pagination Controls
        int gridStartY = getGridStartY();
        int navY = gridStartY + ROWS * (SLOT_SIZE + SPACING) + 6;
        int navBtnW = 46;

        this.prevBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.picker.prev", "◀ Prev"), b -> {
            if (this.currentPage > 0) {
                this.currentPage--;
                refreshGrid();
            }
        }).bounds(startX, navY, navBtnW, 18).build();
        this.addRenderableWidget(this.prevBtn);

        this.nextBtn = Button.builder(Component.translatableWithFallback("pavelet.gui.picker.next", "Next ▶"), b -> {
            if (this.currentPage < getTotalPages(this.cachedFilteredBlocks.size(), PAGE_SIZE) - 1) {
                this.currentPage++;
                refreshGrid();
            }
        }).bounds(startX + gridW - navBtnW, navY, navBtnW, 18).build();
        this.addRenderableWidget(this.nextBtn);

        // Cancel / Back Button (comfortably framed inside modal card)
        int cancelBtnW = 90;
        int cancelY = navY + 18 + 7;
        this.addRenderableWidget(Button.builder(Component.translatableWithFallback("pavelet.gui.btn.cancel", "Cancel"), b -> onClose())
                .tooltip(Tooltip.create(Component.translatableWithFallback("pavelet.gui.picker.cancel.tooltip", "Return to previous screen without selecting.")))
                .bounds(this.width / 2 - cancelBtnW / 2, cancelY, cancelBtnW, 18).build());

        refreshGrid();
    }

    private void refreshGrid() {
        for (Button btn : this.slotButtons) {
            this.removeWidget(btn);
        }
        this.slotButtons.clear();

        int startX = getGridStartX();
        int startY = getGridStartY();

        this.cachedFilteredBlocks = filterBlocks(this.allBlocks, this.searchQuery);
        int totalPages = getTotalPages(this.cachedFilteredBlocks.size(), PAGE_SIZE);
        if (this.currentPage >= totalPages) {
            this.currentPage = Math.max(0, totalPages - 1);
        }

        List<Identifier> pageItems = getPageItems(this.cachedFilteredBlocks, this.currentPage, PAGE_SIZE);

        for (int i = 0; i < pageItems.size(); i++) {
            final Identifier blockId = pageItems.get(i);
            int col = i % COLS;
            int row = i / COLS;
            int slotX = startX + col * (SLOT_SIZE + SPACING);
            int slotY = startY + row * (SLOT_SIZE + SPACING);

            Button slotBtn = new Button(
                    slotX, slotY, SLOT_SIZE, SLOT_SIZE,
                    Component.literal(formatDisplayName(blockId)),
                    b -> selectBlock(blockId),
                    msgSupplier -> msgSupplier.get()
            ) {
                @Override
                protected void extractContents(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
                    int x = this.getX();
                    int y = this.getY();
                    extractor.fill(x, y, x + SLOT_SIZE, y + SLOT_SIZE, 0xAA0B111A);
                    extractor.fill(x, y, x + SLOT_SIZE, y + 1, 0xFF374151);
                    extractor.fill(x, y + SLOT_SIZE - 1, x + SLOT_SIZE, y + SLOT_SIZE, 0xFF1F2937);
                    extractor.fill(x, y, x + 1, y + SLOT_SIZE, 0xFF374151);
                    extractor.fill(x + SLOT_SIZE - 1, y, x + SLOT_SIZE, y + SLOT_SIZE, 0xFF1F2937);

                    ItemStack stack = getStackForBlock(blockId);
                    if (!stack.isEmpty()) {
                        extractor.fakeItem(stack, x + 2, y + 2);
                    } else {
                        extractor.centeredText(font, "?", x + SLOT_SIZE / 2, y + 6, 0xFFAAAAAA);
                    }

                    if (this.isHovered()) {
                        extractor.fill(x + 1, y + 1, x + SLOT_SIZE - 1, y + SLOT_SIZE - 1, 0x66FFFFFF);
                    }
                }
            };
            slotBtn.setTooltip(Tooltip.create(Component.translatableWithFallback(
                    "pavelet.gui.picker.slot_tooltip",
                    "§6%s\n§7%s\n§eClick to select",
                    formatDisplayName(blockId), blockId.toString())));
            this.slotButtons.add(slotBtn);
            this.addRenderableWidget(slotBtn);
        }

        if (this.prevBtn != null) this.prevBtn.active = (this.currentPage > 0);
        if (this.nextBtn != null) this.nextBtn.active = (this.currentPage < totalPages - 1);
    }

    private void selectBlock(Identifier blockId) {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
        if (this.onSelectBlock != null) this.onSelectBlock.accept(blockId);
        onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int totalPages = getTotalPages(this.cachedFilteredBlocks.size(), PAGE_SIZE);
        if (verticalAmount < 0 && this.currentPage < totalPages - 1) {
            this.currentPage++;
            refreshGrid();
            return true;
        } else if (verticalAmount > 0 && this.currentPage > 0) {
            this.currentPage--;
            refreshGrid();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null && this.minecraft.gui != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float delta) {
        int cardW = getCardWidth();
        int cardH = getCardHeight();
        int cardTop = getCardTop();
        int cardBottom = cardTop + cardH;
        int cardLeft = (this.width - cardW) / 2;
        int cardRight = cardLeft + cardW;

        // Draw styled modal frame
        extractor.fill(cardLeft, cardTop, cardRight, cardBottom, 0xEE111822);
        extractor.fill(cardLeft, cardTop, cardRight, cardTop + 1, 0xFF3B4D61);
        extractor.fill(cardLeft, cardBottom - 1, cardRight, cardBottom, 0xFF3B4D61);
        extractor.fill(cardLeft, cardTop, cardLeft + 1, cardBottom, 0xFF3B4D61);
        extractor.fill(cardRight - 1, cardTop, cardRight, cardBottom, 0xFF3B4D61);

        // Advance stratum so all widget buttons and item models render above the background frame
        extractor.nextStratum();

        // Header Title
        extractor.centeredText(this.font,
                Component.literal("§6§l").append(Component.translatableWithFallback("pavelet.gui.picker.title", "Select Palette Block")),
                this.width / 2, cardTop + 8, 0xFFFFFFFF);

        int totalPages = getTotalPages(this.cachedFilteredBlocks.size(), PAGE_SIZE);
        int gridStartY = getGridStartY();

        if (this.cachedFilteredBlocks.isEmpty()) {
            extractor.centeredText(this.font,
                    Component.translatableWithFallback("pavelet.gui.picker.no_matches", "§7No matching blocks found for §e\"%s\"", this.searchQuery),
                    this.width / 2, gridStartY + 50, 0xFFAAAAAA);
        }

        // Page Indicator (compact & clean without overlapping buttons)
        int navY = gridStartY + ROWS * (SLOT_SIZE + SPACING) + 6;
        String pageInfo = String.format("§e%d §7/ §e%d §8(%d)", this.currentPage + 1, totalPages, this.cachedFilteredBlocks.size());
        extractor.centeredText(this.font, Component.literal(pageInfo), this.width / 2, navY + 5, 0xFFFFFFFF);

        super.extractRenderState(extractor, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    public static ItemStack getStackForBlock(Identifier blockId) {
        return BlockPickerHelper.getStackForBlock(blockId);
    }

    public static List<Identifier> getAllAvailableBlocks() {
        return BlockPickerHelper.getAllAvailableBlocks();
    }

    public static List<Identifier> filterBlocks(List<Identifier> blocks, String query) {
        return BlockPickerHelper.filterBlocks(blocks, query);
    }

    public static int getTotalPages(int itemCount, int pageSize) {
        return BlockPickerHelper.getTotalPages(itemCount, pageSize);
    }

    public static List<Identifier> getPageItems(List<Identifier> items, int page, int pageSize) {
        return BlockPickerHelper.getPageItems(items, page, pageSize);
    }

    public static String formatDisplayName(Identifier id) {
        return BlockPickerHelper.formatDisplayName(id);
    }

    public static String formatShortName(String path) {
        return BlockPickerHelper.formatShortName(path);
    }
}
