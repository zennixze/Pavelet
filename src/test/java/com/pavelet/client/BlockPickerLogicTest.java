package com.pavelet.client;

import com.pavelet.client.gui.BlockPickerScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class BlockPickerLogicTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @DisplayName("Filter logic should match query against path and namespace")
    void testFilterLogic() {
        List<Identifier> blocks = List.of(
                Identifier.fromNamespaceAndPath("minecraft", "dirt_path"),
                Identifier.fromNamespaceAndPath("minecraft", "stone_bricks"),
                Identifier.fromNamespaceAndPath("minecraft", "cobblestone"),
                Identifier.fromNamespaceAndPath("minecraft", "sandstone")
        );

        List<Identifier> matched = BlockPickerScreen.filterBlocks(blocks, "stone");

        assertEquals(3, matched.size());
        assertTrue(matched.contains(Identifier.fromNamespaceAndPath("minecraft", "stone_bricks")));
        assertTrue(matched.contains(Identifier.fromNamespaceAndPath("minecraft", "cobblestone")));
        assertTrue(matched.contains(Identifier.fromNamespaceAndPath("minecraft", "sandstone")));

        List<Identifier> brickMatches = BlockPickerScreen.filterBlocks(blocks, "brick");
        assertEquals(1, brickMatches.size());
        assertTrue(brickMatches.contains(Identifier.fromNamespaceAndPath("minecraft", "stone_bricks")));
    }

    @Test
    @DisplayName("Filter logic should match case-insensitively and handle namespace queries")
    void testFilterCaseInsensitiveAndNamespace() {
        List<Identifier> blocks = List.of(
                Identifier.fromNamespaceAndPath("minecraft", "dirt_path"),
                Identifier.fromNamespaceAndPath("pavelet", "custom_stone"),
                Identifier.fromNamespaceAndPath("mod", "granite_bricks")
        );

        List<Identifier> matchedNamespace = BlockPickerScreen.filterBlocks(blocks, "pavelet");
        assertThat(matchedNamespace).containsExactly(Identifier.fromNamespaceAndPath("pavelet", "custom_stone"));

        List<Identifier> matchedUpper = BlockPickerScreen.filterBlocks(blocks, "GRANITE");
        assertThat(matchedUpper).containsExactly(Identifier.fromNamespaceAndPath("mod", "granite_bricks"));

        List<Identifier> emptyQuery = BlockPickerScreen.filterBlocks(blocks, "");
        assertThat(emptyQuery).hasSize(3);

        List<Identifier> nullQuery = BlockPickerScreen.filterBlocks(blocks, null);
        assertThat(nullQuery).hasSize(3);
    }

    @Test
    @DisplayName("Pagination logic should compute correct total pages")
    void testTotalPagesCalculation() {
        assertEquals(1, BlockPickerScreen.getTotalPages(0, 48));
        assertEquals(1, BlockPickerScreen.getTotalPages(10, 48));
        assertEquals(1, BlockPickerScreen.getTotalPages(48, 48));
        assertEquals(2, BlockPickerScreen.getTotalPages(49, 48));
        assertEquals(3, BlockPickerScreen.getTotalPages(100, 48));
    }

    @Test
    @DisplayName("Pagination logic should return correct sublist per page")
    void testPageItemsExtraction() {
        List<Identifier> items = List.of(
                Identifier.fromNamespaceAndPath("minecraft", "a"),
                Identifier.fromNamespaceAndPath("minecraft", "b"),
                Identifier.fromNamespaceAndPath("minecraft", "c"),
                Identifier.fromNamespaceAndPath("minecraft", "d"),
                Identifier.fromNamespaceAndPath("minecraft", "e")
        );

        List<Identifier> page0 = BlockPickerScreen.getPageItems(items, 0, 2);
        assertThat(page0).containsExactly(
                Identifier.fromNamespaceAndPath("minecraft", "a"),
                Identifier.fromNamespaceAndPath("minecraft", "b")
        );

        List<Identifier> page1 = BlockPickerScreen.getPageItems(items, 1, 2);
        assertThat(page1).containsExactly(
                Identifier.fromNamespaceAndPath("minecraft", "c"),
                Identifier.fromNamespaceAndPath("minecraft", "d")
        );

        List<Identifier> page2 = BlockPickerScreen.getPageItems(items, 2, 2);
        assertThat(page2).containsExactly(
                Identifier.fromNamespaceAndPath("minecraft", "e")
        );

        // Out of bounds page clamps
        List<Identifier> pageNegative = BlockPickerScreen.getPageItems(items, -1, 2);
        assertThat(pageNegative).isEqualTo(page0);

        List<Identifier> pageOverflow = BlockPickerScreen.getPageItems(items, 10, 2);
        assertThat(pageOverflow).isEqualTo(page2);
    }

    @Test
    @DisplayName("Name formatting logic should format display names and short names correctly")
    void testNameFormatting() {
        Identifier id = Identifier.fromNamespaceAndPath("minecraft", "deepslate_tiles");
        String displayName = BlockPickerScreen.formatDisplayName(id);
        assertEquals("Deepslate Tiles", displayName);

        String shortName = BlockPickerScreen.formatShortName("deepslate_tiles");
        assertEquals("deeps.", shortName);

        String shortSmall = BlockPickerScreen.formatShortName("dirt");
        assertEquals("dirt", shortSmall);
    }

    @Test
    @DisplayName("getStackForBlock should handle null and fallbacks gracefully")
    void testGetStackForBlock() {
        assertThat(BlockPickerScreen.getStackForBlock(null)).isNotNull();
        assertThat(BlockPickerScreen.getStackForBlock(Identifier.fromNamespaceAndPath("minecraft", "non_existent_xyz"))).isNotNull();
    }

    @Test
    @DisplayName("getAllAvailableBlocks excludes fluids, fire, and operator blocks while keeping dirt_path and building blocks")
    void testGetAllAvailableBlocksFiltersUnsafeBlocks() {
        List<Identifier> available = BlockPickerScreen.getAllAvailableBlocks();
        assertThat(available).isNotEmpty();

        // Safe path building blocks remain present
        assertThat(available).contains(
                Identifier.fromNamespaceAndPath("minecraft", "dirt_path"),
                Identifier.fromNamespaceAndPath("minecraft", "cobblestone"),
                Identifier.fromNamespaceAndPath("minecraft", "gravel"),
                Identifier.fromNamespaceAndPath("minecraft", "stone_bricks")
        );

        // Fluids, fire, operator, and technical blocks are strictly excluded
        assertThat(available).doesNotContain(
                Identifier.fromNamespaceAndPath("minecraft", "water"),
                Identifier.fromNamespaceAndPath("minecraft", "lava"),
                Identifier.fromNamespaceAndPath("minecraft", "fire"),
                Identifier.fromNamespaceAndPath("minecraft", "soul_fire"),
                Identifier.fromNamespaceAndPath("minecraft", "bedrock"),
                Identifier.fromNamespaceAndPath("minecraft", "barrier"),
                Identifier.fromNamespaceAndPath("minecraft", "command_block"),
                Identifier.fromNamespaceAndPath("minecraft", "spawner"),
                Identifier.fromNamespaceAndPath("minecraft", "air"),
                Identifier.fromNamespaceAndPath("minecraft", "light")
        );
    }

    @Test
    @DisplayName("GUI helpers generate unique preset IDs, cycle replaceable tags, and reject invalid/air bound tools")
    void testGuiPresetAndToolValidationHelpers() {
        com.pavelet.data.preset.PathPreset existing = com.pavelet.data.preset.PathPresetManager.FALLBACK_PRESET;
        Identifier uniqueCopy = com.pavelet.client.gui.PaveletPresetEditorTabHelper.generateUniquePresetId(
                existing.id().getPath(), List.of(existing)
        );
        assertThat(uniqueCopy).isNotEqualTo(existing.id());
        assertThat(uniqueCopy.getPath()).startsWith("rustic_dirt_path_");

        // 5-step Ground cycle (no duplicate Soils / c:soils) + legacy #c:soils advancement
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#pavelet:natural_terrains"))
                .isEqualTo("#pavelet:whitelisted_soils");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#pavelet:whitelisted_soils"))
                .isEqualTo("#c:stones");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#c:soils"))
                .isEqualTo("#c:stones");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#c:stones"))
                .isEqualTo("#c:sands");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#c:sands"))
                .isEqualTo("#c:gravels");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.cycleReplaceableTag("#c:gravels"))
                .isEqualTo("#pavelet:natural_terrains");

        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#pavelet:natural_terrains"))
                .isEqualTo("Natural");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#pavelet:whitelisted_soils"))
                .isEqualTo("Soils");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#c:soils"))
                .isEqualTo("Soils");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#c:stones"))
                .isEqualTo("Stones");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#c:sands"))
                .isEqualTo("Sands");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatTagShortLabel("#c:gravels"))
                .isEqualTo("Gravels");
        assertThat(com.pavelet.client.gui.PaveletPresetEditorTabHelper.formatGroundTooltip("#c:stones").getString())
                .contains("Natural uncut stones");

        // Bound tool validation rejects air and nonexistent items, accepts valid items
        assertThat(com.pavelet.client.gui.PaveletScreenSaveHelper.resolveValidBoundTool("minecraft:air")).isNull();
        assertThat(com.pavelet.client.gui.PaveletScreenSaveHelper.resolveValidBoundTool("minecraft:nonexistent_xyz")).isNull();
        assertThat(com.pavelet.client.gui.PaveletScreenSaveHelper.resolveValidBoundTool("iron_shovel"))
                .isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "iron_shovel"));
    }

    @Test
    @DisplayName("PaletteRowRenderer.resolveRowIconStack reflects live palette mutations and guards invalid indices")
    void testResolveRowIconStack() {
        var palette = new java.util.ArrayList<>(List.of(
                new com.pavelet.data.preset.PaletteEntry(
                        Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 70.0, com.pavelet.data.preset.PlacementZone.CORE),
                new com.pavelet.data.preset.PaletteEntry(
                        Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 30.0, com.pavelet.data.preset.PlacementZone.EDGE)
        ));

        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(palette, 0).isEmpty()).isFalse();
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(palette, 1).isEmpty()).isFalse();

        // Live mutation in row 1 updates resolved stack without needing widget reconstruction
        palette.set(1, new com.pavelet.data.preset.PaletteEntry(
                Identifier.fromNamespaceAndPath("minecraft", "stone_bricks"), 30.0, com.pavelet.data.preset.PlacementZone.EDGE));
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(palette, 1).getItem())
                .isEqualTo(net.minecraft.world.item.Items.STONE_BRICKS);

        // Out-of-bounds and null guards return EMPTY safely
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(palette, -1).isEmpty()).isTrue();
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(palette, 2).isEmpty()).isTrue();
        assertThat(com.pavelet.client.gui.PaletteRowRenderer.resolveRowIconStack(null, 0).isEmpty()).isTrue();
    }
}
