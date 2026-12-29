package com.pavelet.data;

import com.pavelet.client.gui.PaveletPresetEditorTabHelper;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.data.preset.PresetValidator;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PresetValidatorTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static PathPreset makePreset(String name, String tag, Identifier fillBlock, List<PaletteEntry> palette) {
        return new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "my_custom_road"),
                1,
                name,
                "preset.pavelet.my_custom_road",
                42L,
                3,
                0.15,
                0.40,
                tag,
                fillBlock,
                true,
                true,
                palette
        );
    }

    @Test
    @DisplayName("Valid personal preset passes validation and clamps out-of-range numeric values")
    void testValidPresetPassesAndSanitizes() {
        PathPreset raw = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "spruce_trail"),
                1,
                "  Spruce Trail  ",
                "preset.pavelet.spruce_trail",
                777L,
                5,
                5.0, // Should clamp to MAX_NOISE_SCALE (1.0)
                0.5,
                "#pavelet:natural_terrains",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 250.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "stone_bricks"), 0.25, PlacementZone.EDGE)
                )
        );

        PresetValidator.ValidationResult result = PresetValidator.validatePersonalPreset(raw);
        assertThat(result.valid()).isTrue();
        assertThat(result.sanitizedPreset()).isNotNull();
        assertThat(result.sanitizedPreset().name()).isEqualTo("Spruce Trail");
        assertThat(result.sanitizedPreset().noiseScale()).isEqualTo(PresetValidator.MAX_NOISE_SCALE);
        assertThat(result.sanitizedPreset().palette().get(0).weight()).isEqualTo(PresetValidator.MAX_PALETTE_WEIGHT);
        assertThat(result.sanitizedPreset().palette().get(1).weight()).isEqualTo(PresetValidator.MIN_PALETTE_WEIGHT);
    }

    @Test
    @DisplayName("All 6 whitelisted terrain tags are accepted and arbitrary/unsafe tags are rejected")
    void testReplaceableTagWhitelist() {
        List<PaletteEntry> palette = List.of(
                new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, PlacementZone.ANY)
        );
        Identifier dirt = Identifier.fromNamespaceAndPath("minecraft", "dirt");

        for (String safeTag : PresetValidator.SAFE_REPLACEABLE_TAG_LIST) {
            assertThat(PresetValidator.validatePersonalPreset(makePreset("Safe", safeTag, dirt, palette)).valid())
                    .as("Expected safe tag %s to pass", safeTag)
                    .isTrue();
        }

        List<String> unsafeTags = List.of(
                "#minecraft:mineable/pickaxe",
                "minecraft:stone_bricks",
                "minecraft:diamond_block",
                "#custom:anything",
                ""
        );
        for (String unsafeTag : unsafeTags) {
            PresetValidator.ValidationResult result = PresetValidator.validatePersonalPreset(
                    makePreset("Unsafe", unsafeTag, dirt, palette));
            assertThat(result.valid()).as("Expected unsafe tag %s to be rejected", unsafeTag).isFalse();
            assertThat(result.errorMessage()).contains("Replaceable tag");
        }
    }

    @Test
    @DisplayName("Disallowed, operator, fluid, and unknown modded blocks are rejected explicitly")
    void testDisallowedPaletteAndFillBlocksRejected() {
        Identifier dirt = Identifier.fromNamespaceAndPath("minecraft", "dirt");
        List<Identifier> badBlocks = List.of(
                Identifier.fromNamespaceAndPath("minecraft", "bedrock"),
                Identifier.fromNamespaceAndPath("minecraft", "barrier"),
                Identifier.fromNamespaceAndPath("minecraft", "command_block"),
                Identifier.fromNamespaceAndPath("minecraft", "water"),
                Identifier.fromNamespaceAndPath("minecraft", "lava"),
                Identifier.fromNamespaceAndPath("minecraft", "tnt"),
                Identifier.fromNamespaceAndPath("minecraft", "spawner"),
                Identifier.fromNamespaceAndPath("fakemod", "nonexistent_brick")
        );

        for (Identifier bad : badBlocks) {
            PathPreset badPalette = makePreset("Bad", "#pavelet:natural_terrains", dirt,
                    List.of(new PaletteEntry(bad, 50.0, PlacementZone.ANY)));
            PresetValidator.ValidationResult res = PresetValidator.validatePersonalPreset(badPalette);
            assertThat(res.valid()).as("Expected block %s to be rejected in palette", bad).isFalse();
            assertThat(res.errorMessage()).contains(bad.toString());

            PathPreset badFill = makePreset("BadFill", "#pavelet:natural_terrains", bad,
                    List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 50.0, PlacementZone.ANY)));
            assertThat(PresetValidator.validatePersonalPreset(badFill).valid())
                    .as("Expected block %s to be rejected as fillBlock", bad)
                    .isFalse();
        }
    }

    @Test
    @DisplayName("Oversized name, oversized palette, and invalid numbers are rejected")
    void testBoundsRejections() {
        Identifier dirt = Identifier.fromNamespaceAndPath("minecraft", "dirt");
        List<PaletteEntry> simplePalette = List.of(
                new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 50.0, PlacementZone.ANY)
        );

        // Blank & oversized name
        assertThat(PresetValidator.validatePersonalPreset(
                makePreset("   ", "#pavelet:natural_terrains", dirt, simplePalette)).valid()).isFalse();
        assertThat(PresetValidator.validatePersonalPreset(
                makePreset("A".repeat(PresetValidator.MAX_NAME_LENGTH + 1), "#pavelet:natural_terrains", dirt, simplePalette)).valid()).isFalse();

        // Palette > MAX_PALETTE_ENTRIES
        List<PaletteEntry> hugePalette = new ArrayList<>();
        for (int i = 0; i < PresetValidator.MAX_PALETTE_ENTRIES + 1; i++) {
            hugePalette.add(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 10.0, PlacementZone.ANY));
        }
        assertThat(PresetValidator.validatePersonalPreset(
                makePreset("Huge", "#pavelet:natural_terrains", dirt, hugePalette)).valid()).isFalse();

        // NaN noiseScale
        PathPreset nanNoise = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "nan_test"), 1, "NaN", "k", 1L, 3,
                Double.NaN, 0.4, "#pavelet:natural_terrains", dirt, true, true, simplePalette
        );
        assertThat(PresetValidator.validatePersonalPreset(nanNoise).valid()).isFalse();

        // Clamped copy name always stays within MAX_NAME_LENGTH
        String longCopy = PaveletPresetEditorTabHelper.buildClampedCopyName("VeryLongPresetName".repeat(5));
        assertThat(longCopy.length()).isLessThanOrEqualTo(PresetValidator.MAX_NAME_LENGTH);
        assertThat(longCopy).endsWith(" (Copy)");
        assertThat(PresetValidator.validatePersonalPreset(
                makePreset(longCopy, "#pavelet:natural_terrains", dirt, simplePalette)).valid()).isTrue();
    }
}
