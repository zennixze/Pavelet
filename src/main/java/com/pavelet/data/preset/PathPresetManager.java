package com.pavelet.data.preset;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages path presets loaded from data packs and the global config directory (config/pavelet/presets/).
 * Tracks preset origin (built-in, datapack, or custom config) and provides deterministic sorted views.
 */
public class PathPresetManager implements ResourceManagerReloadListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(PathPresetManager.class);
    private static final String PRESETS_DIRECTORY = "pavelet_presets";
    private static final String JSON_EXTENSION = ".json";

    public enum PresetOrigin {
        BUILTIN,
        DATAPACK,
        CONFIG
    }

    public static final PathPreset FALLBACK_PRESET = new PathPreset(
            Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
            1,
            "Rustic Dirt Path",
            "preset.pavelet.rustic_dirt_path",
            42L,
            3,
            0.15,
            0.40,
            "#pavelet:natural_terrains",
            Identifier.fromNamespaceAndPath("minecraft", "dirt"),
            true,
            true,
            List.of(
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 70.0, PlacementZone.CORE),
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "coarse_dirt"), 30.0, PlacementZone.ANY),
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 25.0, PlacementZone.EDGE),
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "stone"), 15.0, PlacementZone.EDGE),
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "gravel"), 20.0, PlacementZone.EDGE),
                    new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "rooted_dirt"), 15.0, PlacementZone.BORDER)
            )
    );

    private static final Map<Identifier, PathPreset> PRESETS = new ConcurrentHashMap<>();
    private static final Set<Identifier> DATAPACK_PRESET_IDS = ConcurrentHashMap.newKeySet();

    public static synchronized void init() {
        LOGGER.info("[Pavelet] Initializing PathPresetManager...");
        PRESETS.clear();
        DATAPACK_PRESET_IDS.clear();
        PresetDiskIO.loadBuiltinPresets();
        PresetDiskIO.ensureConfigPresetsSeeded();
        PresetDiskIO.loadConfigPresets();
        if (!PRESETS.containsKey(FALLBACK_PRESET.id())) {
            PRESETS.put(FALLBACK_PRESET.id(), FALLBACK_PRESET);
        }
        LOGGER.info("[Pavelet] Loaded {} path preset(s) during startup", PRESETS.size());
    }

    /**
     * Reloads presets from a live server ResourceManager (preserving datapack presets) plus config overrides.
     * Falls back to {@link #init()} if manager is null.
     */
    public static synchronized void reloadFromResourceManager(ResourceManager manager) {
        if (manager == null) {
            init();
            return;
        }
        new PathPresetManager().onResourceManagerReload(manager);
    }

    /**
     * Atomically replaces the client-side preset registry with the server's authoritative synced presets.
     */
    public static synchronized void replaceAllPresets(List<PathPreset> syncedPresets) {
        PRESETS.clear();
        DATAPACK_PRESET_IDS.clear();
        if (syncedPresets != null) {
            for (PathPreset preset : syncedPresets) {
                if (preset != null && preset.id() != null) {
                    PRESETS.put(preset.id(), preset);
                }
            }
        }
        if (!PRESETS.containsKey(FALLBACK_PRESET.id())) {
            PRESETS.put(FALLBACK_PRESET.id(), FALLBACK_PRESET);
        }
    }

    public static boolean isBuiltinPreset(Identifier id) {
        return PresetDiskIO.isBuiltinPresetId(id);
    }

    public static boolean isDatapackPreset(Identifier id) {
        return id != null && DATAPACK_PRESET_IDS.contains(id) && !isBuiltinPreset(id);
    }

    public static boolean isDeletableCustomPreset(Identifier id) {
        return id != null && !isBuiltinPreset(id) && !isDatapackPreset(id);
    }

    public static PresetOrigin getPresetOrigin(Identifier id) {
        if (isBuiltinPreset(id)) {
            return PresetOrigin.BUILTIN;
        }
        if (isDatapackPreset(id)) {
            return PresetOrigin.DATAPACK;
        }
        return PresetOrigin.CONFIG;
    }

    public static boolean savePresetToConfig(PathPreset preset) {
        return PresetDiskIO.savePresetToConfig(preset);
    }

    public static boolean deletePresetFromConfig(Identifier presetId) {
        return PresetDiskIO.deletePresetFromConfig(presetId);
    }

    public static boolean resetBuiltinPreset(Identifier presetId) {
        return PresetDiskIO.resetBuiltinPreset(presetId);
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        LOGGER.info("[Pavelet] Reloading path presets from data packs and config directory...");
        Map<Identifier, PathPreset> loaded = new ConcurrentHashMap<>();
        Set<Identifier> datapackIds = ConcurrentHashMap.newKeySet();

        Map<Identifier, Resource> resources = manager.listResources(PRESETS_DIRECTORY,
                id -> id.getPath().endsWith(JSON_EXTENSION));

        for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
            Identifier fileId = entry.getKey();
            String path = fileId.getPath();
            String presetPath = path.substring(PRESETS_DIRECTORY.length() + 1, path.length() - JSON_EXTENSION.length());
            Identifier presetId = Identifier.fromNamespaceAndPath(fileId.getNamespace(), presetPath);

            try (var reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                JsonElement json = JsonParser.parseReader(reader);
                PathPreset preset = PathPreset.CODEC.parse(JsonOps.INSTANCE, json)
                                .getOrThrow(msg -> new IllegalStateException("Invalid preset JSON: " + msg));
                loaded.put(presetId, preset.withId(presetId));
                if (!PresetDiskIO.isBuiltinPresetId(presetId)) {
                    datapackIds.add(presetId);
                }
                LOGGER.debug("[Pavelet] Loaded path preset '{}'", presetId);
            } catch (Exception e) {
                LOGGER.error("[Pavelet] Failed to load path preset from '{}'", fileId, e);
            }
        }

        if (!loaded.containsKey(FALLBACK_PRESET.id())) {
            loaded.put(FALLBACK_PRESET.id(), FALLBACK_PRESET);
        }

        synchronized (PathPresetManager.class) {
            PRESETS.clear();
            PRESETS.putAll(loaded);
            DATAPACK_PRESET_IDS.clear();
            DATAPACK_PRESET_IDS.addAll(datapackIds);
            PresetDiskIO.loadConfigPresets();
        }
        LOGGER.info("[Pavelet] Successfully loaded {} path preset(s) ({} from datapacks)", PRESETS.size(), datapackIds.size());
    }

    public static PathPreset getPreset(Identifier id) {
        if (id == null) {
            return FALLBACK_PRESET;
        }
        return PRESETS.getOrDefault(id, FALLBACK_PRESET);
    }

    public static boolean hasPreset(Identifier id) {
        return id != null && PRESETS.containsKey(id);
    }

    public static List<Identifier> getAllPresetIds() {
        if (PRESETS.isEmpty()) {
            return List.of(FALLBACK_PRESET.id());
        }
        return PRESETS.keySet().stream()
                .sorted(Comparator.comparing(Identifier::toString))
                .toList();
    }

    public static Collection<PathPreset> getAllPresets() {
        if (PRESETS.isEmpty()) {
            return List.of(FALLBACK_PRESET);
        }
        return PRESETS.values().stream()
                .sorted(Comparator.comparing(p -> p.id().toString()))
                .toList();
    }

    public static void registerPreset(PathPreset preset) {
        if (preset != null && preset.id() != null) {
            PRESETS.put(preset.id(), preset);
        }
    }

    public static void unregisterPreset(Identifier presetId) {
        if (presetId != null) {
            PRESETS.remove(presetId);
            DATAPACK_PRESET_IDS.remove(presetId);
        }
    }
}
