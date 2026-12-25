package com.pavelet.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PlacementZone;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PathPresetJsonTest {

    @Test
    @DisplayName("PaletteEntry serializes and deserializes via Codec with PlacementZone")
    void testPaletteEntryCodec() {
        PaletteEntry entry = new PaletteEntry(
                Identifier.fromNamespaceAndPath("minecraft", "dirt_path"),
                60.0,
                PlacementZone.CORE
        );

        JsonElement json = PaletteEntry.CODEC.encodeStart(JsonOps.INSTANCE, entry)
                .getOrThrow(msg -> new AssertionError("Encoding failed: " + msg));

        PaletteEntry decoded = PaletteEntry.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(msg -> new AssertionError("Decoding failed: " + msg));

        assertThat(decoded).isEqualTo(entry);
        assertThat(decoded.blockId()).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"));
        assertThat(decoded.weight()).isEqualTo(60.0);
        assertThat(decoded.zone()).isEqualTo(PlacementZone.CORE);
    }

    @Test
    @DisplayName("PaletteEntry constructor validates inputs")
    void testPaletteEntryValidation() {
        assertThatThrownBy(() -> new PaletteEntry(null, 10.0, PlacementZone.ANY))
                .isInstanceOf(NullPointerException.class);

        assertThatThrownBy(() -> new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt"), -1.0, PlacementZone.ANY))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("PathPreset roundtrips through Codec serialization with edgeJitter")
    void testPathPresetCodecRoundtrip() {
        PathPreset preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test_preset"),
                1,
                "Test Preset",
                "preset.pavelet.test",
                777L,
                4,
                0.25,
                0.40,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "coarse_dirt"),
                false,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 70.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 30.0, PlacementZone.EDGE)
                )
        );

        JsonElement json = PathPreset.CODEC.encodeStart(JsonOps.INSTANCE, preset)
                .getOrThrow(msg -> new AssertionError("Encoding failed: " + msg));

        PathPreset decoded = PathPreset.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(msg -> new AssertionError("Decoding failed: " + msg));

        assertThat(decoded.formatVersion()).isEqualTo(preset.formatVersion());
        assertThat(decoded.name()).isEqualTo(preset.name());
        assertThat(decoded.translationKey()).isEqualTo(preset.translationKey());
        assertThat(decoded.seed()).isEqualTo(preset.seed());
        assertThat(decoded.defaultRadius()).isEqualTo(preset.defaultRadius());
        assertThat(decoded.noiseScale()).isEqualTo(preset.noiseScale());
        assertThat(decoded.edgeJitter()).isEqualTo(preset.edgeJitter());
        assertThat(decoded.replaceableTag()).isEqualTo(preset.replaceableTag());
        assertThat(decoded.fillBlock()).isEqualTo(preset.fillBlock());
        assertThat(decoded.terraformSteepSections()).isEqualTo(preset.terraformSteepSections());
        assertThat(decoded.clearFoliage()).isEqualTo(preset.clearFoliage());
        assertThat(decoded.palette()).containsExactlyElementsOf(preset.palette());
    }

    @Test
    @DisplayName("PathPreset selectBlock accurately chooses palette blocks based on normalized distance")
    void testPathPresetZonedSelectBlock() {
        PathPreset preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                1,
                "Rustic Dirt Path",
                "preset.pavelet.rustic_dirt_path",
                42L,
                3,
                0.15,
                0.35,
                "#pavelet:whitelisted_soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, PlacementZone.EDGE)
                )
        );

        // Core zone (d=0.1) -> dirt_path
        assertThat(preset.selectBlock(0.5, 0.1)).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"));

        // Edge zone (d=0.9) -> cobblestone
        assertThat(preset.selectBlock(0.5, 0.9)).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"));
    }

    @Test
    @DisplayName("PathPreset shouldPreservePlacement protects inner-zone blocks from outer-zone overwrite")
    void testPathPresetShouldPreservePlacement() {
        PathPreset preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                1,
                "Rustic Dirt Path",
                "preset.pavelet.rustic_dirt_path",
                42L,
                3,
                0.15,
                0.35,
                "#pavelet:whitelisted_soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, PlacementZone.EDGE)
                )
        );

        Identifier dirtPath = Identifier.fromNamespaceAndPath("minecraft", "dirt_path");
        Identifier cobblestone = Identifier.fromNamespaceAndPath("minecraft", "cobblestone");
        Identifier grass = Identifier.fromNamespaceAndPath("minecraft", "grass_block");

        // CORE block (maxDistance = 0.65) must be preserved when new stroke is at edge (dist = 0.85 > 0.65)
        assertThat(preset.shouldPreservePlacement(dirtPath, 0.85)).isTrue();

        // CORE block is NOT preserved when new stroke is also in core (dist = 0.30 <= 0.65)
        assertThat(preset.shouldPreservePlacement(dirtPath, 0.30)).isFalse();

        // EDGE block (maxDistance = 1.0) is NOT preserved when new stroke is in core (dist = 0.20 <= 1.0)
        assertThat(preset.shouldPreservePlacement(cobblestone, 0.20)).isFalse();

        // Non-palette block is never preserved
        assertThat(preset.shouldPreservePlacement(grass, 0.85)).isFalse();
        assertThat(preset.shouldPreservePlacement(grass, 0.10)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "rustic_dirt_path.json",
            "stone_cobble_road.json",
            "gravel_trail.json",
            "desert_sandstone_path.json",
            "taiga_forest_trail.json",
            "snowy_frost_path.json"
    })
    @DisplayName("Built-in preset JSON resources exist and deserialize validly")
    void testBuiltinPresetJsonFiles(String filename) {
        String resourcePath = "/data/pavelet/pavelet_presets/" + filename;
        InputStream in = getClass().getResourceAsStream(resourcePath);
        assertThat(in)
                .as("Resource file %s must exist in data/pavelet/pavelet_presets/", resourcePath)
                .isNotNull();

        InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        JsonElement json = JsonParser.parseReader(reader);

        PathPreset preset = PathPreset.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(msg -> new AssertionError("Failed to parse " + filename + ": " + msg));

        assertThat(preset.name()).isNotBlank();
        assertThat(preset.translationKey()).isNotBlank();
        assertThat(preset.defaultRadius()).isBetween(1, 5);
        assertThat(preset.noiseScale()).isGreaterThan(0.0);
        assertThat(preset.edgeJitter()).isBetween(0.0, 1.0);
        assertThat(preset.replaceableTag()).isNotBlank();
        assertThat(preset.fillBlock()).isNotNull();
        assertThat(preset.palette()).isNotEmpty();

        double totalWeight = preset.palette().stream().mapToDouble(PaletteEntry::weight).sum();
        assertThat(totalWeight).isGreaterThan(0.0);
    }

    @Test
    @DisplayName("PathPresetManager fallback preset is returned when preset is missing or null")
    void testPresetManagerFallback() {
        PathPreset presetNull = PathPresetManager.getPreset(null);
        assertThat(presetNull).isNotNull();
        assertThat(presetNull.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));

        PathPreset presetMissing = PathPresetManager.getPreset(Identifier.fromNamespaceAndPath("unknown", "unknown"));
        assertThat(presetMissing).isNotNull();
        assertThat(presetMissing.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));
    }

    @Test
    @DisplayName("PlacementZone weightMultiplier smoothly tapers CORE, EDGE, and BORDER while staying positive when matching")
    void testPlacementZoneWeightMultiplier() {
        for (int step = 0; step <= 100; step++) {
            double d = step / 100.0;
            for (PlacementZone zone : PlacementZone.values()) {
                double m = zone.weightMultiplier(d);
                if (zone.matches(d)) {
                    assertThat(m)
                            .as("%s at d=%.2f must be in (0, 1]", zone, d)
                            .isGreaterThan(0.0)
                            .isLessThanOrEqualTo(1.0);
                } else {
                    assertThat(m).as("%s outside range at d=%.2f must be 0", zone, d).isEqualTo(0.0);
                }
            }
        }

        // CORE holds full strength through inner core and tapers off toward 0.65
        assertThat(PlacementZone.CORE.weightMultiplier(0.20)).isEqualTo(1.0);
        assertThat(PlacementZone.CORE.weightMultiplier(0.52)).isBetween(0.25, 0.80);
        assertThat(PlacementZone.CORE.weightMultiplier(0.65)).isLessThan(0.20);

        // EDGE peaks on road shoulders (0.60..0.75) and tapers down toward outer border (1.0)
        assertThat(PlacementZone.EDGE.weightMultiplier(0.40)).isLessThan(0.30);
        assertThat(PlacementZone.EDGE.weightMultiplier(0.68)).isEqualTo(1.0);
        assertThat(PlacementZone.EDGE.weightMultiplier(1.00)).isBetween(0.15, 0.25);

        // BORDER ramps in smoothly from 0.70 and holds full strength across outermost rim (0.85..1.0)
        assertThat(PlacementZone.BORDER.weightMultiplier(0.70)).isBetween(0.20, 0.35);
        assertThat(PlacementZone.BORDER.weightMultiplier(0.90)).isEqualTo(1.0);
        assertThat(PlacementZone.BORDER.weightMultiplier(1.00)).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Outer border of built-in rustic and taiga presets favors earthy BORDER blocks over grey stone")
    void testOuterBorderFavorsBiomeBlendingBlocks() {
        PathPreset rustic = PathPresetManager.FALLBACK_PRESET;
        int samples = 1000;
        int earthyBorderCount = 0;
        int greyEdgeCount = 0;
        for (int i = 0; i < samples; i++) {
            double u = (i + 0.5) / samples;
            Identifier picked = rustic.selectBlock(u, 0.95);
            if (picked.equals(Identifier.fromNamespaceAndPath("minecraft", "rooted_dirt"))
                    || picked.equals(Identifier.fromNamespaceAndPath("minecraft", "coarse_dirt"))) {
                earthyBorderCount++;
            } else if (picked.equals(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"))
                    || picked.equals(Identifier.fromNamespaceAndPath("minecraft", "gravel"))) {
                greyEdgeCount++;
            }
        }

        assertThat((double) earthyBorderCount / samples)
                .as("Rustic Dirt Path outer rim (d=0.95) must be predominantly earthy soil blocks")
                .isGreaterThan(0.80);
        assertThat((double) greyEdgeCount / samples)
                .as("Grey stone/gravel accents on outer rim must stay subtle (< 15%)")
                .isLessThan(0.15);
    }
}
