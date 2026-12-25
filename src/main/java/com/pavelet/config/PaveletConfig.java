package com.pavelet.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuration model and handler for Pavelet.
 * Uses lightweight, native GSON JSON serialization with zero external UI dependencies.
 */
public class PaveletConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static PaveletConfig currentInstance = new PaveletConfig();

    public static final String GHOST_STYLE_TEXTURED = "textured";
    public static final String GHOST_STYLE_TINTED = "tinted";
    public static final String GHOST_STYLE_WIREFRAME = "wireframe";
    public static final float MIN_GHOST_OPACITY = 0.20f;
    public static final float MAX_GHOST_OPACITY = 0.85f;
    public static final float DEFAULT_GHOST_OPACITY = 0.55f;

    // ==========================================
    // Client Options: Visuals & Controls
    // ==========================================

    public boolean showWaypointPreview = true;
    public boolean showWaypointWidthPreview = true;
    public boolean showDynamicGhostLine = true;
    public boolean showGhostBlockFills = true;
    public String ghostBlockStyle = GHOST_STYLE_TEXTURED;
    public float ghostBlockOpacity = DEFAULT_GHOST_OPACITY;
    public boolean showCoopPreviews = true;
    public boolean showContextualHud = true;
    public boolean showActionBarFeedback = true;
    public boolean interceptMouseScroll = true;
    public boolean invertScrollDirection = false;
    public boolean enableBlueprintAutoPick = false;
    public boolean confirmBeforeBuild = true;

    // ==========================================
    // Common / Gameplay Defaults
    // ==========================================

    public String defaultTool = "minecraft:wooden_shovel";
    public int defaultRadius = 3;
    public int ticksPerBatch = 50;
    public int maxSegmentLength = 128;
    public int maxTotalPathLength = 512;
    public boolean requireMaterialsInSurvival = true;
    public boolean consumeToolDurability = true;
    public boolean survivalProximityMode = true;
    public double survivalReachDistance = 4.5;
    public int survivalBlocksPerSecond = 2;
    public boolean requireCorrectToolType = true;
    public boolean protectCoreZone = true;
    public boolean allowSurvivalAutoBuild = true;
    public boolean allowCustomPlayerPresets = true;

    /**
     * Resolves the config file path safely across runtime and test environments.
     */
    public static Path getConfigPath() {
        try {
            return FabricLoader.getInstance().getConfigDir().resolve("pavelet.json");
        } catch (Throwable ignored) {
            return Path.of("config", "pavelet.json");
        }
    }

    /**
     * Retrieves the current configuration instance.
     */
    public static PaveletConfig getInstance() {
        return currentInstance;
    }

    /**
     * Sets the active configuration instance (primarily for tests or resets) and syncs batch budget.
     */
    public static void setInstance(PaveletConfig instance) {
        if (instance != null) {
            instance.validate();
            currentInstance = instance;
            com.pavelet.core.generator.PathBuildQueue.getInstance().setBatchBudget(instance.ticksPerBatch);
        }
    }

    /**
     * Loads the configuration from disk.
     */
    public static void load() {
        try {
            Path path = getConfigPath();
            if (Files.exists(path)) {
                String json = Files.readString(path, StandardCharsets.UTF_8);
                PaveletConfig loaded = GSON.fromJson(json, PaveletConfig.class);
                if (loaded != null) {
                    applyLegacyMigrations(loaded, json);
                    loaded.validate();
                    currentInstance = loaded;
                    com.pavelet.core.generator.PathBuildQueue.getInstance().setBatchBudget(loaded.ticksPerBatch);
                    LOGGER.info("[Pavelet] Configuration loaded successfully from {}", path);
                    return;
                }
            } else {
                LOGGER.info("[Pavelet] Config file not found, creating default pavelet.json at {}", path);
                save();
                return;
            }
        } catch (Exception e) {
            LOGGER.warn("[Pavelet] Could not load config from disk, using defaults: {}", e.getMessage());
        }
        currentInstance.validate();
        com.pavelet.core.generator.PathBuildQueue.getInstance().setBatchBudget(currentInstance.ticksPerBatch);
    }

    /**
     * Saves the current configuration to disk using an atomic temporary file move.
     */
    public static void save() {
        getInstance().validate();
        try {
            Path path = getConfigPath();
            if (path.getParent() != null && !Files.exists(path.getParent())) {
                Files.createDirectories(path.getParent());
            }
            Path tempPath = path.resolveSibling("pavelet.json.tmp");
            Files.writeString(tempPath, GSON.toJson(getInstance()), StandardCharsets.UTF_8);
            try {
                Files.move(tempPath, path, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            LOGGER.info("[Pavelet] Configuration saved successfully to {}", path);
        } catch (Exception e) {
            LOGGER.error("[Pavelet] Failed to save config to disk", e);
        }
    }

    /**
     * Validates and clamps configuration values to ensure safe bounds.
     */
    public void validate() {
        this.defaultRadius = Math.clamp(this.defaultRadius, 1, 5);
        this.ticksPerBatch = Math.clamp(this.ticksPerBatch, 5, 500);
        this.maxSegmentLength = Math.max(1, this.maxSegmentLength);
        this.maxTotalPathLength = Math.max(1, this.maxTotalPathLength);
        this.survivalReachDistance = Math.clamp(this.survivalReachDistance, 2.0, 6.0);
        this.survivalBlocksPerSecond = Math.clamp(this.survivalBlocksPerSecond, 1, 10);

        this.ghostBlockStyle = normalizeGhostStyle(this.ghostBlockStyle);
        this.showGhostBlockFills = !GHOST_STYLE_WIREFRAME.equals(this.ghostBlockStyle);
        if (Float.isNaN(this.ghostBlockOpacity) || Float.isInfinite(this.ghostBlockOpacity)) {
            this.ghostBlockOpacity = DEFAULT_GHOST_OPACITY;
        } else {
            this.ghostBlockOpacity = Math.clamp(this.ghostBlockOpacity, MIN_GHOST_OPACITY, MAX_GHOST_OPACITY);
        }

        if (this.defaultTool == null || this.defaultTool.isBlank()) {
            this.defaultTool = "minecraft:wooden_shovel";
        } else {
            this.defaultTool = this.defaultTool.trim();
            if (!this.defaultTool.contains(":")) {
                this.defaultTool = "minecraft:" + this.defaultTool;
            }
        }
    }

    public static String normalizeGhostStyle(String style) {
        if (style == null || style.isBlank()) {
            return GHOST_STYLE_TEXTURED;
        }
        return switch (style.trim().toLowerCase(java.util.Locale.ROOT)) {
            case GHOST_STYLE_TINTED -> GHOST_STYLE_TINTED;
            case GHOST_STYLE_WIREFRAME -> GHOST_STYLE_WIREFRAME;
            default -> GHOST_STYLE_TEXTURED;
        };
    }

    public static String cycleGhostStyle(String currentStyle) {
        return switch (normalizeGhostStyle(currentStyle)) {
            case GHOST_STYLE_TEXTURED -> GHOST_STYLE_TINTED;
            case GHOST_STYLE_TINTED -> GHOST_STYLE_WIREFRAME;
            default -> GHOST_STYLE_TEXTURED;
        };
    }

    public static String formatGhostStyleLabel(String style) {
        return switch (normalizeGhostStyle(style)) {
            case GHOST_STYLE_TINTED -> "Tinted";
            case GHOST_STYLE_WIREFRAME -> "Wireframe";
            default -> "Textured";
        };
    }

    private static void applyLegacyMigrations(PaveletConfig loaded, String rawJson) {
        if (loaded == null || rawJson == null || rawJson.isBlank()) {
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            // Preserve legacy showGhostBlockFills=false preference when upgrading from older pavelet.json
            if (parsed.isJsonObject()) {
                var obj = parsed.getAsJsonObject();
                boolean missingStyle = !obj.has("ghostBlockStyle") || obj.get("ghostBlockStyle").isJsonNull();
                if (missingStyle && !loaded.showGhostBlockFills) {
                    loaded.ghostBlockStyle = GHOST_STYLE_WIREFRAME;
                }
            }
        } catch (Exception ignored) {
            if (!rawJson.contains("\"ghostBlockStyle\"") && !loaded.showGhostBlockFills) {
                loaded.ghostBlockStyle = GHOST_STYLE_WIREFRAME;
            }
        }
    }

    /**
     * Serializes this configuration instance to a formatted JSON string.
     */
    public String toJson() {
        return GSON.toJson(this);
    }

    /**
     * Deserializes a configuration instance from a JSON string.
     */
    public static PaveletConfig fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new PaveletConfig();
        }
        PaveletConfig config = GSON.fromJson(json, PaveletConfig.class);
        if (config != null) {
            applyLegacyMigrations(config, json);
            config.validate();
            return config;
        }
        return new PaveletConfig();
    }
}
