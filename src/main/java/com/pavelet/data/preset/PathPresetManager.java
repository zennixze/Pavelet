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
    private static final Set<Identifier> SERVER_PRESET_IDS = ConcurrentHashMap.newKeySet();
    private static final Map<Identifier, PathPreset> PERSONAL_PRESETS = new ConcurrentHashMap<>();

    public static synchronized void init() {
        LOGGER.info("[Pavelet] Initializing PathPresetManager...");
        PRESETS.clear();
        DATAPACK_PRESET_IDS.clear();
        SERVER_PRESET_IDS.clear();
        PERSONAL_PRESETS.clear();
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
     * Atomically replaces the client-side server preset registry with the server's authoritative synced presets.
     */
    public static synchronized void replaceAllPresets(List<PathPreset> syncedPresets) {
        PRESETS.clear();
        DATAPACK_PRESET_IDS.clear();
        SERVER_PRESET_IDS.clear();
        PERSONAL_PRESETS.clear();
        if (syncedPresets != null) {
            for (PathPreset preset : syncedPresets) {
                if (preset != null && preset.id() != null) {
                    PRESETS.put(preset.id(), preset);
                    SERVER_PRESET_IDS.add(preset.id());
                }
            }
        }
        if (!PRESETS.containsKey(FALLBACK_PRESET.id())) {
            PRESETS.put(FALLBACK_PRESET.id(), FALLBACK_PRESET);
            SERVER_PRESET_IDS.add(FALLBACK_PRESET.id());
        }
    }

    /**
     * Merges synced remote server presets (stored in {@code PRESETS}, read-only, taking precedence on ID collisions)
     * with non-colliding local custom presets from config/pavelet/presets/ (stored separately in {@code PERSONAL_PRESETS}
     * so server-side registry lookups never confuse personal client presets with server presets).
     */
    public static synchronized void mergeServerAndLocalPresets(List<PathPreset> syncedServerPresets) {
        mergeServerAndLocalPresets(syncedServerPresets, PresetDiskIO.readConfigPresetsFromDisk());
    }

    /**
     * Pure testable overload merging server presets with a provided list of local custom presets.
     */
    public static synchronized void mergeServerAndLocalPresets(
            List<PathPreset> syncedServerPresets,
            List<PathPreset> localDiskPresets
    ) {
        replaceAllPresets(syncedServerPresets);
        if (localDiskPresets != null) {
            for (PathPreset local : localDiskPresets) {
                if (local == null || local.id() == null) {
                    continue;
                }
                Identifier id = local.id();
                if (SERVER_PRESET_IDS.contains(id) || PresetDiskIO.isBuiltinPresetId(id)) {
                    continue;
                }
                PERSONAL_PRESETS.put(id, local);
            }
        }
    }

    public static boolean isServerPreset(Identifier id) {
        return id != null && SERVER_PRESET_IDS.contains(id);
    }

    public static boolean isPersonalLocalPreset(Identifier id) {
        return id != null && PERSONAL_PRESETS.containsKey(id) && !SERVER_PRESET_IDS.contains(id);
    }

    public static boolean isRemoteMergedMode() {
        return !SERVER_PRESET_IDS.isEmpty();
    }

    public static boolean isBuiltinPreset(Identifier id) {
        return PresetDiskIO.isBuiltinPresetId(id);
    }

    public static boolean isDatapackPreset(Identifier id) {
        return id != null && DATAPACK_PRESET_IDS.contains(id) && !isBuiltinPreset(id);
    }

    public static boolean isDeletableCustomPreset(Identifier id) {
        return id != null && !isBuiltinPreset(id) && !isDatapackPreset(id) && !isServerPreset(id);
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

    /**
     * Saves a personal custom preset to local config disk and keeps it strictly in {@code PERSONAL_PRESETS}
     * when connected to a remote server. Never overwrites a server-owned or built-in preset.
     */
    public static synchronized boolean savePersonalPresetToConfig(PathPreset preset) {
        if (preset == null || preset.id() == null || isServerPreset(preset.id()) || isBuiltinPreset(preset.id())) {
            return false;
        }
        if (isRemoteMergedMode()) {
            boolean saved = PresetDiskIO.writePresetFileOnly(preset);
            if (saved) {
                PERSONAL_PRESETS.put(preset.id(), preset);
            }
            return saved;
        }
        return PresetDiskIO.savePresetToConfig(preset);
    }

    public static synchronized boolean deletePersonalPresetFromConfig(Identifier presetId) {
        if (presetId == null || !isDeletableCustomPreset(presetId)) {
            return false;
        }
        if (isRemoteMergedMode()) {
            boolean deleted = PresetDiskIO.deletePresetFileOnly(presetId);
            PERSONAL_PRESETS.remove(presetId);
            return deleted;
        }
        return PresetDiskIO.deletePresetFromConfig(presetId);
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
            SERVER_PRESET_IDS.clear();
            PERSONAL_PRESETS.clear();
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

    /**
     * Resolves a preset on the client, checking authoritative server/local presets first
     * and then personal client presets before falling back to {@link #FALLBACK_PRESET}.
     */
    public static PathPreset getClientPreset(Identifier id) {
        if (id == null) {
            return FALLBACK_PRESET;
        }
        PathPreset serverOrLocal = PRESETS.get(id);
        if (serverOrLocal != null) {
            return serverOrLocal;
        }
        PathPreset personal = PERSONAL_PRESETS.get(id);
        return personal != null ? personal : FALLBACK_PRESET;
    }

    /**
     * Returns true if {@code id} exists in either server/local presets or client personal presets.
     */
    public static boolean hasClientPreset(Identifier id) {
        return id != null && (PRESETS.containsKey(id) || PERSONAL_PRESETS.containsKey(id));
    }

    public static List<Identifier> getAvailablePresetIds(boolean includePersonal) {
        if (!includePersonal || PERSONAL_PRESETS.isEmpty()) {
            return getAllPresetIds();
        }
        java.util.Set<Identifier> merged = new java.util.HashSet<>(PRESETS.keySet());
        merged.addAll(PERSONAL_PRESETS.keySet());
        if (merged.isEmpty()) {
            return List.of(FALLBACK_PRESET.id());
        }
        return merged.stream()
                .sorted(Comparator.comparing(Identifier::toString))
                .toList();
    }

    public static List<PathPreset> getAvailablePresets(boolean includePersonal) {
        if (!includePersonal || PERSONAL_PRESETS.isEmpty()) {
            return List.copyOf(getAllPresets());
        }
        Map<Identifier, PathPreset> merged = new java.util.HashMap<>(PERSONAL_PRESETS);
        merged.putAll(PRESETS); // Server presets always take precedence on ID collisions
        if (merged.isEmpty()) {
            return List.of(FALLBACK_PRESET);
        }
        return merged.values().stream()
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
            PERSONAL_PRESETS.remove(presetId);
        }
    }
}
