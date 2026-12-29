package com.pavelet.data.preset;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Handles disk file I/O operations and resource seeding for Pavelet path presets.
 * Supports root config presets (pavelet:<name>) and namespaced subdirectories (<namespace>/<path>.json).
 */
public final class PresetDiskIO {

    private static final Logger LOGGER = LoggerFactory.getLogger(PresetDiskIO.class);
    private static final String JSON_EXTENSION = ".json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final String[] BUILTIN_PRESET_FILES = {
            "rustic_dirt_path.json",
            "stone_cobble_road.json",
            "gravel_trail.json",
            "desert_sandstone_path.json",
            "taiga_forest_trail.json",
            "snowy_frost_path.json"
    };

    private static final Set<Identifier> BUILTIN_PRESET_IDS = Set.of(
            Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
            Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"),
            Identifier.fromNamespaceAndPath("pavelet", "gravel_trail"),
            Identifier.fromNamespaceAndPath("pavelet", "desert_sandstone_path"),
            Identifier.fromNamespaceAndPath("pavelet", "taiga_forest_trail"),
            Identifier.fromNamespaceAndPath("pavelet", "snowy_frost_path")
    );

    private PresetDiskIO() {}

    public static boolean isBuiltinPresetId(Identifier id) {
        return id != null && BUILTIN_PRESET_IDS.contains(id);
    }

    public static Path getConfigPresetsDir() {
        try {
            return FabricLoader.getInstance().getConfigDir().resolve("pavelet").resolve("presets");
        } catch (Throwable ignored) {
            return Path.of("config", "pavelet", "presets");
        }
    }

    public static PathPreset loadSingleBuiltinPreset(Identifier presetId) {
        if (!isBuiltinPresetId(presetId)) {
            return null;
        }
        String file = presetId.getPath() + JSON_EXTENSION;
        try (InputStream in = PathPresetManager.class.getResourceAsStream("/data/pavelet/pavelet_presets/" + file)) {
            if (in != null) {
                try (var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    JsonElement json = JsonParser.parseReader(reader);
                    PathPreset preset = PathPreset.CODEC.parse(JsonOps.INSTANCE, json)
                            .getOrThrow(msg -> new IllegalStateException("Invalid preset JSON in " + file + ": " + msg));
                    return preset.withId(presetId);
                }
            }
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Failed to load built-in preset {}", file, e);
        }
        return presetId.equals(PathPresetManager.FALLBACK_PRESET.id()) ? PathPresetManager.FALLBACK_PRESET : null;
    }

    public static void loadBuiltinPresets() {
        for (String file : BUILTIN_PRESET_FILES) {
            String presetName = file.substring(0, file.length() - JSON_EXTENSION.length());
            Identifier presetId = Identifier.fromNamespaceAndPath("pavelet", presetName);
            PathPreset preset = loadSingleBuiltinPreset(presetId);
            if (preset != null) {
                PathPresetManager.registerPreset(preset);
            }
        }
    }

    public static void ensureConfigPresetsSeeded() {
        try {
            Path presetsDir = getConfigPresetsDir();
            if (!Files.exists(presetsDir)) {
                Files.createDirectories(presetsDir);
                LOGGER.info("[Pavelet] Created global presets directory at {}", presetsDir);
            }

            Path readme = presetsDir.resolve("README.txt");
            if (!Files.exists(readme)) {
                String readmeContent = """
                        ==================================================================
                        PAVELET - PATH PRESETS DIRECTORY
                        ==================================================================
                        Files placed here (*.json) are automatically loaded by Pavelet
                        and will be available across all singleplayer worlds and servers!
                        Non-pavelet namespace overrides may be placed in <namespace>/<path>.json.

                        You can also create and edit presets in-game via:
                        Mod Menu -> Pavelet -> Path Presets

                        To reload after manual edits, run:
                        /pavelet reload (or /reload)
                        ==================================================================
                        """;
                Files.writeString(readme, readmeContent, StandardCharsets.UTF_8);
            }

            int seededCount = 0;
            for (String file : BUILTIN_PRESET_FILES) {
                Path target = presetsDir.resolve(file);
                if (!Files.exists(target)) {
                    try (InputStream in = PathPresetManager.class.getResourceAsStream("/data/pavelet/pavelet_presets/" + file)) {
                        if (in != null) {
                            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                            seededCount++;
                        }
                    }
                }
            }
            if (seededCount > 0) {
                LOGGER.info("[Pavelet] Seeded {} missing built-in preset(s) into config/pavelet/presets/", seededCount);
            }
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Failed to seed default presets into config directory", e);
        }
    }

    /**
     * Resolves a preset Identifier to its relative path inside config/pavelet/presets/.
     * Root pavelet presets map to <path>.json; non-pavelet namespaces map to <namespace>/<path>.json.
     */
    public static Path resolvePresetFile(Path presetsDir, Identifier presetId) {
        String namespace = presetId.getNamespace();
        String path = presetId.getPath();
        String relative = "pavelet".equals(namespace)
                ? path + JSON_EXTENSION
                : namespace + "/" + path + JSON_EXTENSION;
        return resolveSafePresetPath(presetsDir, relative);
    }

    /**
     * Parses a file path relative to config/pavelet/presets/ back into its preset Identifier.
     */
    public static Identifier parsePresetIdFromRelativePath(Path relativePath) {
        String normalized = relativePath.toString().replace('\\', '/');
        if (!normalized.endsWith(JSON_EXTENSION)) {
            return null;
        }
        String withoutExt = normalized.substring(0, normalized.length() - JSON_EXTENSION.length());
        int slashIdx = withoutExt.indexOf('/');
        if (slashIdx < 0) {
            return Identifier.tryParse("pavelet:" + withoutExt);
        }
        String namespace = withoutExt.substring(0, slashIdx);
        String path = withoutExt.substring(slashIdx + 1);
        if (namespace.isBlank() || path.isBlank()) {
            return null;
        }
        return Identifier.tryParse(namespace + ":" + path);
    }

    public static boolean presetFileExists(Identifier presetId) {
        if (presetId == null) {
            return false;
        }
        try {
            Path presetsDir = getConfigPresetsDir();
            if (!Files.exists(presetsDir)) {
                return false;
            }
            return Files.exists(resolvePresetFile(presetsDir, presetId));
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * Reads all valid JSON presets from config/pavelet/presets/ without mutating PathPresetManager.
     */
    public static List<PathPreset> readConfigPresetsFromDisk() {
        List<PathPreset> loaded = new ArrayList<>();
        try {
            Path presetsDir = getConfigPresetsDir();
            if (!Files.exists(presetsDir)) {
                return loaded;
            }

            try (Stream<Path> stream = Files.walk(presetsDir, 6)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(JSON_EXTENSION))
                        .forEach(file -> {
                            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                                Path relative = presetsDir.relativize(file);
                                Identifier presetId = parsePresetIdFromRelativePath(relative);
                                if (presetId == null) {
                                    LOGGER.warn("[Pavelet] Skipping preset file with invalid identifier path: {}", relative);
                                    return;
                                }

                                JsonElement json = JsonParser.parseReader(reader);
                                PathPreset preset = PathPreset.CODEC.parse(JsonOps.INSTANCE, json)
                                        .getOrThrow(msg -> new IllegalStateException("Invalid preset JSON in " + file + ": " + msg));

                                loaded.add(preset.withId(presetId));
                            } catch (Exception e) {
                                LOGGER.error("[Pavelet] Failed to load preset from config file {}", file, e);
                            }
                        });
            }
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Error scanning config presets directory", e);
        }
        return loaded;
    }

    public static void loadConfigPresets() {
        for (PathPreset preset : readConfigPresetsFromDisk()) {
            PathPresetManager.registerPreset(preset);
        }
    }

    private static Path resolveSafePresetPath(Path presetsDir, String filename) {
        Path normalizedRoot = presetsDir.normalize();
        Path target = normalizedRoot.resolve(filename).normalize();
        if (!target.startsWith(normalizedRoot) || target.equals(normalizedRoot)) {
            throw new SecurityException("Illegal path traversal attempt detected: " + filename);
        }
        return target;
    }

    public static boolean writePresetFileOnly(PathPreset preset) {
        if (preset == null || preset.id() == null) {
            return false;
        }
        try {
            Path presetsDir = getConfigPresetsDir();
            if (!Files.exists(presetsDir)) {
                Files.createDirectories(presetsDir);
            }

            Path file = resolvePresetFile(presetsDir, preset.id());
            if (file.getParent() != null && !Files.exists(file.getParent())) {
                Files.createDirectories(file.getParent());
            }

            JsonElement json = PathPreset.CODEC.encodeStart(JsonOps.INSTANCE, preset)
                    .getOrThrow(msg -> new IllegalStateException("Failed to encode preset: " + msg));

            String formattedJson = GSON.toJson(json);
            Files.writeString(file, formattedJson, StandardCharsets.UTF_8);
            LOGGER.info("[Pavelet] Saved preset '{}' to {}", preset.id(), file);
            return true;
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Failed to save preset '{}' to config directory", preset.id(), e);
            return false;
        }
    }

    public static boolean savePresetToConfig(PathPreset preset) {
        boolean saved = writePresetFileOnly(preset);
        if (saved) {
            PathPresetManager.registerPreset(preset);
        }
        return saved;
    }

    public static boolean deletePresetFileOnly(Identifier presetId) {
        if (presetId == null) {
            return false;
        }
        try {
            Path presetsDir = getConfigPresetsDir();
            Path file = resolvePresetFile(presetsDir, presetId);
            boolean deleted = Files.deleteIfExists(file);
            LOGGER.info("[Pavelet] Deleted preset '{}' (file deleted: {})", presetId, deleted);
            return deleted;
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Failed to delete preset '{}'", presetId, e);
            return false;
        }
    }

    /**
     * Deletes a custom preset from disk and unregisters it.
     * Built-in presets and datapack presets are protected and cannot be deleted.
     */
    public static boolean deletePresetFromConfig(Identifier presetId) {
        if (presetId == null || !PathPresetManager.isDeletableCustomPreset(presetId)) {
            return false;
        }

        boolean deleted = deletePresetFileOnly(presetId);
        PathPresetManager.unregisterPreset(presetId);
        return deleted;
    }

    /**
     * Resets a built-in preset back to its original JAR definition and overwrites its seeded config copy.
     */
    public static boolean resetBuiltinPreset(Identifier presetId) {
        if (!isBuiltinPresetId(presetId)) {
            return false;
        }
        PathPreset original = loadSingleBuiltinPreset(presetId);
        if (original == null) {
            return false;
        }
        return savePresetToConfig(original);
    }
}
