package com.pavelet.gametest;

import com.pavelet.client.gui.BlockPickerScreen;
import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PathPresetManager;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import static com.pavelet.gametest.GameTestSupport.*;

/**
 * Automates Session A (GUI scenarios S-01 to S-03):
 * - Main Menu [Local Config] badge & Materials tab out-of-world guard
 * - In-memory draft discard via Cancel vs disk persistence via Save & Apply
 * - Tab 1 Presets (+ New, Copy, built-in Reset, custom Delete + ConfirmScreen, Tag cycle)
 * - BlockPickerScreen modal (9x4 / 36-item grid, real-time "granite" filter, survival-safe exclusion)
 * - Tab 2 Visuals (independent Contextual HUD vs Action Bar Feedback toggles)
 * - Tab 3 Gameplay (2-page navigation & Survival Auto-Build toggle)
 * - GUI Scale 2 & 3 layout screenshots
 */
public final class GuiClientGameTests {

    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-gametest-gui");

    private GuiClientGameTests() {}

    public static void runMainMenuGuiSuite(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] === Starting Session A: Main Menu & 4-Tab GUI ===");
        resetConfigDefaults(context);
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(client -> {
            client.options.guiScale().set(2);
            client.resizeGui();
        });
        context.waitTicks(2);

        testMainMenuBadgeMaterialsGuardAndDraftCancel(context);
        testPresetsCrudAndBlockPickerModal(context);
        testVisualsAndGameplayTwoPagesAndGuiScales(context);
        testGuiPaginationPresetsAndPalette(context);

        // Restore clean defaults before entering world suites
        resetConfigDefaults(context);
        context.runOnClient(client -> {
            client.options.guiScale().set(2);
            client.resizeGui();
        });
        context.waitTick();
        LOGGER.info("[Pavelet GameTest] === Session A PASSED ===");
    }

    /**
     * S-01: Main Menu [Local Config], Materials out-of-world guard, Cancel discards drafts, Save & Apply persists.
     */
    private static void testMainMenuBadgeMaterialsGuardAndDraftCancel(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] S-01: Main Menu badge, Materials guard & draft Cancel/Save");
        openPaveletConfig(context);

        assertTrue(screenContainsText(context, "[Local Config]"),
                "Main Menu PaveletPresetScreen must display [Local Config] badge");

        // Materials tab out-of-world guard
        clickButtonContaining(context, "Materials");
        assertTrue(screenContainsText(context, "Material Checklist is available only in-game"),
                "Materials tab must display out-of-world notice on Title Screen");

        // Switch to Gameplay, change Default Radius to 4, then switch to Visuals & toggle Ghost Line OFF
        clickButtonContaining(context, "Gameplay");
        setSliderFraction(context, "Default Radius", 0.75); // 1 + round(0.75 * 4) = 4

        clickButtonContaining(context, "Visual");
        clickButtonContaining(context, "Dynamic Next-Node Ghost Line");

        // Click Cancel -> must discard both edits without modifying config/pavelet.json
        clickButtonExact(context, "Cancel");
        context.waitForScreen(TitleScreen.class);

        PaveletConfig afterCancel = context.computeOnClient(client -> {
            PaveletConfig.load();
            return PaveletConfig.getInstance();
        });
        assertEquals(3, afterCancel.defaultRadius, "Cancel must not persist Default Radius change");
        assertTrue(afterCancel.showDynamicGhostLine, "Cancel must not persist Dynamic Ghost Line change");

        // Now reopen, change Default Radius to 4, and click Save & Apply
        openPaveletConfig(context);
        clickButtonContaining(context, "Gameplay");
        setSliderFraction(context, "Default Radius", 0.75);
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(TitleScreen.class);

        PaveletConfig afterSave = context.computeOnClient(client -> {
            PaveletConfig.load();
            return PaveletConfig.getInstance();
        });
        assertEquals(4, afterSave.defaultRadius, "Save & Apply must persist Default Radius = 4");
    }

    /**
     * S-02: Tab 1 Presets (+ New, Copy, built-in Reset, custom Delete + ConfirmScreen, Tag cycle) & BlockPickerScreen.
     */
    private static void testPresetsCrudAndBlockPickerModal(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] S-02: Presets CRUD, ConfirmScreen & BlockPickerScreen modal");
        openPaveletConfig(context);
        captureScreenshot(context, "01_gui_presets_tab");

        // 1. Built-in preset protection -> Reset button (not Delete) with ConfirmScreen
        clickButtonContaining(context, "Rustic Dirt Path");
        assertTrue(isButtonActive(context, "Reset"),
                "Built-in preset Rustic Dirt Path must show active Reset button");
        clickButtonExact(context, "Reset");
        context.waitForScreen(ConfirmScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(PaveletPresetScreen.class);

        // 2. + New custom preset -> rename, adjust jitter, cycle replaceable Tag
        clickButtonExact(context, "+ New");
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            List<EditBox> boxes = getEditBoxes(screen);
            assertTrue(!boxes.isEmpty(), "Preset editor must contain Name EditBox");
            boxes.get(0).setValue("Taman Kota");
        });
        context.waitTick();
        setSliderFraction(context, "Jitter:", 0.35);

        String groundBefore = context.computeOnClient(client ->
                stripFormatting(findButton(ClientCompat.getScreen(client), s -> s.startsWith("Ground:")).getMessage().getString()));
        assertEquals("Ground: Natural", groundBefore, "New preset must default to Ground: Natural");
        clickButtonContaining(context, "Ground:");
        String groundAfter = context.computeOnClient(client ->
                stripFormatting(findButton(ClientCompat.getScreen(client), s -> s.startsWith("Ground:")).getMessage().getString()));
        assertEquals("Ground: Soils", groundAfter, "Clicking Ground button must cycle to Ground: Soils");

        // 3. Open BlockPickerScreen via Pick button -> verify 9x4 grid (36 slots), search "granite", survival-safe filter
        clickButtonContaining(context, "Pick");
        context.waitForScreen(BlockPickerScreen.class);
        assertEquals(36, BlockPickerScreen.PAGE_SIZE, "BlockPickerScreen must use 9x4 (36 items/page) grid");

        // Verify survival-safe filtering excludes fluids and operator blocks
        List<Identifier> allPickerBlocks = BlockPickerScreen.getAllAvailableBlocks();
        assertFalse(allPickerBlocks.contains(Identifier.fromNamespaceAndPath("minecraft", "water")),
                "BlockPicker must exclude minecraft:water");
        assertFalse(allPickerBlocks.contains(Identifier.fromNamespaceAndPath("minecraft", "lava")),
                "BlockPicker must exclude minecraft:lava");
        assertFalse(allPickerBlocks.contains(Identifier.fromNamespaceAndPath("minecraft", "command_block")),
                "BlockPicker must exclude minecraft:command_block");

        // Filter for "granite" via real EditBox responder & capture screenshot
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            List<EditBox> boxes = getEditBoxes(screen);
            assertTrue(!boxes.isEmpty(), "BlockPickerScreen must have a search EditBox");
            boxes.get(0).setValue("granite");
        });
        context.waitTicks(2);
        captureScreenshot(context, "02_gui_block_picker_granite");

        // Select Polished Granite from filtered grid
        clickButtonContaining(context, "Polished Granite");
        context.waitForScreen(PaveletPresetScreen.class);

        // Save & Apply -> verify "Taman Kota" persisted into PathPresetManager
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(TitleScreen.class);

        Identifier createdId = context.computeOnClient(client ->
                PathPresetManager.getAllPresets().stream()
                        .filter(p -> "Taman Kota".equals(p.name()))
                        .map(p -> p.id())
                        .findFirst()
                        .orElse(null));
        assertTrue(createdId != null, "Custom preset 'Taman Kota' must be persisted on Save & Apply");
        boolean hasPolishedGranite = context.computeOnClient(client ->
                PathPresetManager.getPreset(createdId).palette().stream()
                        .anyMatch(e -> Identifier.fromNamespaceAndPath("minecraft", "polished_granite").equals(e.blockId())));
        assertTrue(hasPolishedGranite, "Selected block 'minecraft:polished_granite' must be present in saved preset palette");

        // 4. Reopen -> Copy custom preset -> Delete both custom copies via ConfirmScreen
        openPaveletConfig(context);
        clickButtonContaining(context, "Taman Kota");
        clickButtonExact(context, "Copy");
        clickButtonExact(context, "Delete");
        context.waitForScreen(ConfirmScreen.class);
        clickButtonExact(context, "Delete");
        context.waitForScreen(PaveletPresetScreen.class);

        // Also delete Taman Kota to leave preset list clean
        clickButtonContaining(context, "Taman Kota");
        clickButtonExact(context, "Delete");
        context.waitForScreen(ConfirmScreen.class);
        clickButtonExact(context, "Delete");
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(TitleScreen.class);

        boolean stillExists = context.computeOnClient(client -> PathPresetManager.hasPreset(createdId));
        assertFalse(stillExists, "Deleted custom preset must be removed after Save & Apply");
    }

    /**
     * S-03: Tab 2 Visuals (independent Contextual HUD vs Action Bar Feedback) + Tab 3 Gameplay 2 pages + GUI Scale 3.
     */
    private static void testVisualsAndGameplayTwoPagesAndGuiScales(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] S-03: Visuals toggle independence, Gameplay 2 pages & GUI Scale 3");
        openPaveletConfig(context);

        // Tab 2 Visuals
        clickButtonContaining(context, "Visual");
        captureScreenshot(context, "03_gui_visuals_tab");

        // Keep Contextual HUD: ON, turn Action Bar Feedback: OFF
        assertTrue(screenContainsText(context, "Ghost Style: Textured"), "Ghost Style should default to Textured");
        assertTrue(screenContainsText(context, "Ghost Opacity: 55%"), "Ghost Opacity should default to 55%");
        assertTrue(screenContainsText(context, "Contextual HUD: ON"), "Contextual HUD should start ON");
        assertTrue(screenContainsText(context, "Action Bar Feedback: ON"), "Action Bar Feedback should start ON");
        assertTrue(screenContainsText(context, "Blueprint Auto-Pick: OFF"), "Blueprint Auto-Pick must default to OFF");
        assertTrue(screenContainsText(context, "Confirm Before Build: ON"), "Confirm Before Build must default to ON");

        // Cycle Ghost Style: Textured -> Tinted -> Wireframe (disables Opacity slider) -> Textured (re-enables)
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Tinted"), "First click must switch Ghost Style to Tinted");
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Wireframe"), "Second click must switch Ghost Style to Wireframe");
        assertFalse(isSliderActive(context, "Ghost Opacity"), "Ghost Opacity slider must disable when Ghost Style is Wireframe");
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Textured"), "Third click must cycle back to Textured");
        assertTrue(isSliderActive(context, "Ghost Opacity"), "Ghost Opacity slider must re-enable when Ghost Style is Textured");

        clickButtonContaining(context, "Action Bar Feedback:");
        assertTrue(screenContainsText(context, "Action Bar Feedback: OFF"), "Action Bar Feedback must toggle OFF");
        assertTrue(screenContainsText(context, "Contextual HUD: ON"), "Contextual HUD must stay ON independently");

        // Tab 3 Gameplay Page 1/2 and Page 2/2
        clickButtonContaining(context, "Gameplay");
        assertTrue(screenContainsText(context, "1/2"), "Gameplay tab must open on page 1/2");
        assertTrue(screenContainsText(context, "Require Survival Materials"), "Gameplay page 1/2 must show Require Survival Materials");
        captureScreenshot(context, "04_gui_gameplay_page1");

        clickButtonExact(context, "▶");
        assertTrue(screenContainsText(context, "2/2"), "Clicking ▶ must navigate to Gameplay page 2/2");
        assertTrue(screenContainsText(context, "Survival Proximity Mode"), "Gameplay page 2/2 must show Survival Proximity Mode");
        assertTrue(screenContainsText(context, "Survival Auto-Build: ON"), "Gameplay page 2/2 must show Survival Auto-Build: ON");
        assertTrue(screenContainsText(context, "Custom Player Presets: ON"), "Gameplay page 2/2 must show Custom Player Presets: ON");
        captureScreenshot(context, "05_gui_gameplay_page2");

        // Save & verify independent persistence of showContextualHud vs showActionBarFeedback
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(TitleScreen.class);

        PaveletConfig saved = context.computeOnClient(client -> {
            PaveletConfig.load();
            return PaveletConfig.getInstance();
        });
        assertTrue(saved.showContextualHud, "showContextualHud must remain true after Save & Apply");
        assertFalse(saved.showActionBarFeedback, "showActionBarFeedback must persist as false independently");

        // Also test GUI Scale 3 layout rendering cleanly + Ko-fi link opens native ConfirmLinkScreen safely
        context.runOnClient(client -> {
            client.options.guiScale().set(3);
            client.resizeGui();
        });
        context.waitTick();
        openPaveletConfig(context);
        assertTrue(isButtonActive(context, "Ko-fi"), "Bottom-right Ko-fi button must render actively at GUI Scale 3");
        captureScreenshot(context, "06_gui_scale3_presets");
        clickButtonContaining(context, "Ko-fi");
        context.waitForScreen(ConfirmLinkScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(TitleScreen.class);
    }

    /**
     * M-10 (GUI Pagination): >6 presets in left list & >5 palette entries in right table paginate cleanly via ▼ / ▲.
     */
    private static void testGuiPaginationPresetsAndPalette(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] M-10 (GUI): Preset list (>6) & Palette rows (>5) pagination");
        context.runOnClient(client -> {
            client.options.guiScale().set(2);
            client.resizeGui();
        });
        context.waitTick();
        openPaveletConfig(context);

        // Create 10 extra draft presets (total >= 14 presets -> exceeds maxVisiblePresets even at 1280x720 Scale 2)
        for (int i = 0; i < 10; i++) {
            clickButtonExact(context, "+ New");
        }

        // Add 10 extra palette blocks (total 12 palette rows -> exceeds maxPalRows even at 1280x720 Scale 2)
        String[] extraBlocks = {
                "minecraft:stone", "minecraft:granite", "minecraft:diorite", "minecraft:andesite",
                "minecraft:gravel", "minecraft:sandstone", "minecraft:bricks", "minecraft:mud_bricks",
                "minecraft:coarse_dirt", "minecraft:mossy_cobblestone"
        };
        for (String blockId : extraBlocks) {
            context.runOnClient(client -> {
                Screen screen = ClientCompat.getScreen(client);
                List<EditBox> boxes = getEditBoxes(screen);
                assertTrue(!boxes.isEmpty(), "Presets tab must contain New Block EditBox");
                // Last EditBox on screen is newBlockInput
                boxes.get(boxes.size() - 1).setValue(blockId);
            });
            context.waitTick();
            clickButtonExact(context, "+ Add");
        }

        // Verify BOTH left (preset list) and right (palette table) pagination buttons ▲ & ▼ exist
        int downCount = context.computeOnClient(c -> findButtonsExactSortedByX(ClientCompat.getScreen(c), "▼").size());
        int upCount = context.computeOnClient(c -> findButtonsExactSortedByX(ClientCompat.getScreen(c), "▲").size());
        assertEquals(2, downCount, "Both left preset list and right palette table must render ▼ pagination buttons");
        assertEquals(2, upCount, "Both left preset list and right palette table must render ▲ pagination buttons");

        // Click left preset ▼, right palette ▼, verify offsets shift, capture screenshot, then click ▲ back to 0
        clickButtonExactByXOrder(context, "▼", 0);
        clickButtonExactByXOrder(context, "▼", 1);
        int[] offsetsAfterDown = readPaginationOffsets(context);
        assertTrue(offsetsAfterDown[0] > 0, "Left preset list ▼ must increment presetPageOffset, got " + offsetsAfterDown[0]);
        assertTrue(offsetsAfterDown[1] > 0, "Right palette table ▼ must increment palettePageOffset, got " + offsetsAfterDown[1]);
        captureScreenshot(context, "06b_gui_pagination_presets_palette");

        clickButtonExactByXOrder(context, "▲", 0);
        clickButtonExactByXOrder(context, "▲", 1);
        int[] offsetsAfterUp = readPaginationOffsets(context);
        assertEquals(0, offsetsAfterUp[0], "Left preset list ▲ must return presetPageOffset to 0");
        assertEquals(0, offsetsAfterUp[1], "Right palette table ▲ must return palettePageOffset to 0");

        // Discard draft pagination presets cleanly via Cancel
        clickButtonExact(context, "Cancel");
        context.waitForScreen(TitleScreen.class);
    }

    private static int[] readPaginationOffsets(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen instanceof PaveletPresetScreen, "Expected PaveletPresetScreen");
            try {
                var presetField = PaveletPresetScreen.class.getDeclaredField("presetPageOffset");
                var paletteField = PaveletPresetScreen.class.getDeclaredField("palettePageOffset");
                presetField.setAccessible(true);
                paletteField.setAccessible(true);
                return new int[]{presetField.getInt(screen), paletteField.getInt(screen)};
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("Failed to read pagination offsets", e);
            }
        });
    }

    private static void openPaveletConfig(ClientGameTestContext context) {
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        context.waitTicks(2);
    }
}
