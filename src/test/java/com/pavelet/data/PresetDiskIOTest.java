package com.pavelet.data;

import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.data.preset.PresetDiskIO;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PresetDiskIOTest {

    @Test
    @DisplayName("savePresetToConfig rejects path traversal attempt in preset ID")
    void testSavePresetPathTraversal() {
        Identifier traversalId = Identifier.fromNamespaceAndPath("pavelet", "../../malicious_preset");
        PathPreset dangerousPreset = new PathPreset(
                traversalId,
                1,
                "Dangerous Path",
                "preset.pavelet.dangerous",
                12345L,
                3,
                0.15,
                0.40,
                "#pavelet:whitelisted_soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 100.0, PlacementZone.ANY))
        );

        // SecurityException caught internally in savePresetToConfig and returns false
        boolean result = PresetDiskIO.savePresetToConfig(dangerousPreset);
        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("deletePresetFromConfig rejects path traversal attempt in preset ID")
    void testDeletePresetPathTraversal() {
        Identifier traversalId = Identifier.fromNamespaceAndPath("pavelet", "../../malicious_preset");
        boolean result = PresetDiskIO.deletePresetFromConfig(traversalId);
        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("resolvePresetFile and parsePresetIdFromRelativePath preserve non-pavelet namespaces")
    void testNamespaceRelativePathRoundtrip() {
        java.nio.file.Path root = java.nio.file.Path.of("config", "pavelet", "presets");

        Identifier builtinId = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        java.nio.file.Path builtinFile = PresetDiskIO.resolvePresetFile(root, builtinId);
        assertThat(root.relativize(builtinFile).toString().replace('\\', '/')).isEqualTo("rustic_dirt_path.json");
        assertThat(PresetDiskIO.parsePresetIdFromRelativePath(root.relativize(builtinFile))).isEqualTo(builtinId);

        Identifier customNsId = Identifier.fromNamespaceAndPath("mymod", "nether_road");
        java.nio.file.Path customNsFile = PresetDiskIO.resolvePresetFile(root, customNsId);
        assertThat(root.relativize(customNsFile).toString().replace('\\', '/')).isEqualTo("mymod/nether_road.json");
        assertThat(PresetDiskIO.parsePresetIdFromRelativePath(root.relativize(customNsFile))).isEqualTo(customNsId);
    }

    @Test
    @DisplayName("Built-in presets are protected from deletion and replaceAllPresets swaps atomically in sorted order")
    void testBuiltinDeleteProtectionAndReplaceAllPresets() {
        Identifier builtinId = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        assertThat(com.pavelet.data.preset.PathPresetManager.isBuiltinPreset(builtinId)).isTrue();
        assertThat(com.pavelet.data.preset.PathPresetManager.isBuiltinPreset(
                Identifier.fromNamespaceAndPath("pavelet", "taiga_forest_trail"))).isTrue();
        assertThat(com.pavelet.data.preset.PathPresetManager.isBuiltinPreset(
                Identifier.fromNamespaceAndPath("pavelet", "snowy_frost_path"))).isTrue();
        assertThat(com.pavelet.data.preset.PathPresetManager.isDeletableCustomPreset(builtinId)).isFalse();
        assertThat(PresetDiskIO.deletePresetFromConfig(builtinId)).isFalse();
        assertThat(PresetDiskIO.deletePresetFromConfig(
                Identifier.fromNamespaceAndPath("pavelet", "taiga_forest_trail"))).isFalse();
        assertThat(PresetDiskIO.deletePresetFromConfig(
                Identifier.fromNamespaceAndPath("pavelet", "snowy_frost_path"))).isFalse();

        List<PathPreset> before = List.copyOf(com.pavelet.data.preset.PathPresetManager.getAllPresets());
        try {
            PathPreset zPreset = new PathPreset(
                    Identifier.fromNamespaceAndPath("custom", "zeta"), 1, "Zeta", "preset.custom.zeta",
                    1L, 2, 0.1, 0.2, "#pavelet:natural_terrains",
                    Identifier.fromNamespaceAndPath("minecraft", "dirt"), true, true,
                    List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, PlacementZone.ANY))
            );
            PathPreset aPreset = new PathPreset(
                    Identifier.fromNamespaceAndPath("custom", "alpha"), 1, "Alpha", "preset.custom.alpha",
                    2L, 2, 0.1, 0.2, "#pavelet:natural_terrains",
                    Identifier.fromNamespaceAndPath("minecraft", "dirt"), true, true,
                    List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "gravel"), 100.0, PlacementZone.ANY))
            );

            com.pavelet.data.preset.PathPresetManager.replaceAllPresets(List.of(zPreset, aPreset));
            List<Identifier> ids = com.pavelet.data.preset.PathPresetManager.getAllPresetIds();
            assertThat(ids).containsExactly(
                    Identifier.fromNamespaceAndPath("custom", "alpha"),
                    Identifier.fromNamespaceAndPath("custom", "zeta"),
                    com.pavelet.data.preset.PathPresetManager.FALLBACK_PRESET.id()
            );
        } finally {
            com.pavelet.data.preset.PathPresetManager.replaceAllPresets(before);
        }
    }
}
