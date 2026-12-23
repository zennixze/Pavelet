package com.pavelet.data.preset;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Shared security and bounds validator for path presets across client GUI and server receivers.
 * Single source of truth for survival-safe palette blocks and whitelisted terrain replacement tags.
 */
public final class PresetValidator {

    public static final int MAX_PALETTE_ENTRIES = 32;
    public static final int MAX_NAME_LENGTH = 64;
    public static final int MAX_TRANSLATION_KEY_LENGTH = 128;
    public static final int MAX_TAG_LENGTH = 128;
    public static final double MIN_NOISE_SCALE = 0.01;
    public static final double MAX_NOISE_SCALE = 1.0;
    public static final double MIN_PALETTE_WEIGHT = 1.0;
    public static final double MAX_PALETTE_WEIGHT = 100.0;

    /**
     * Clean 5-option terrain tag cycle exposed in the GUI Ground selector (no duplicate Soils / c:soils).
     */
    public static final List<String> GUI_REPLACEABLE_TAG_LIST = List.of(
            "#pavelet:natural_terrains",
            "#pavelet:whitelisted_soils",
            "#c:stones",
            "#c:sands",
            "#c:gravels"
    );

    /**
     * Full server-approved whitelist of terrain replacement tags (includes legacy {@code #c:soils} for backwards compatibility).
     */
    public static final List<String> SAFE_REPLACEABLE_TAG_LIST = List.of(
            "#pavelet:natural_terrains",
            "#pavelet:whitelisted_soils",
            "#c:soils",
            "#c:stones",
            "#c:sands",
            "#c:gravels"
    );

    public static final Set<String> SAFE_REPLACEABLE_TAGS = Set.copyOf(SAFE_REPLACEABLE_TAG_LIST);

    private static final Set<String> EXCLUDED_BLOCK_PATHS = Set.of(
            "air", "void_air", "cave_air",
            "moving_piston", "piston_head",
            "bubble_column", "end_gateway", "end_portal", "nether_portal",
            "structure_void", "light",
            "water", "lava", "fire", "soul_fire",
            "bedrock", "barrier",
            "command_block", "chain_command_block", "repeating_command_block",
            "structure_block", "jigsaw",
            "spawner", "trial_spawner", "vault",
            "end_portal_frame", "reinforced_deepslate",
            "dragon_egg", "budding_amethyst",
            "frosted_ice", "powder_snow", "farmland",
            "tnt", "respawn_anchor", "petrified_oak_slab",
            "test_block", "test_instance_block"
    );

    public record ValidationResult(boolean valid, PathPreset sanitizedPreset, String errorMessage) {
        public static ValidationResult ok(PathPreset preset) {
            return new ValidationResult(true, preset, null);
        }

        public static ValidationResult rejected(String reason) {
            return new ValidationResult(false, null, reason);
        }
    }

    private PresetValidator() {}

    /**
     * Returns true if the given replaceableTag is in the strict server-approved terrain tag whitelist.
     */
    public static boolean isSafeReplaceableTag(String tag) {
        return tag != null && SAFE_REPLACEABLE_TAGS.contains(tag.trim());
    }

    /**
     * Returns true if the given block identifier is a safe, placeable palette block
     * (excludes fluids, fire, operator/technical blocks, wall/potted variants, and non-item blocks except dirt_path).
     */
    public static boolean isAllowedPaletteBlock(Identifier id) {
        if (id == null) {
            return false;
        }
        String path = id.getPath();
        if (EXCLUDED_BLOCK_PATHS.contains(path)) return false;
        if (path.endsWith("_wall_sign") || path.endsWith("_wall_hanging_sign")
                || path.endsWith("_wall_fan") || path.endsWith("_wall_torch")
                || path.endsWith("_wall_head") || path.endsWith("_wall_skull")
                || path.endsWith("_wall_banner") || path.endsWith("_cake")) {
            return false;
        }
        if (path.startsWith("potted_") || path.startsWith("attached_") || path.startsWith("infested_")) {
            return false;
        }
        try {
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                return false;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block == Blocks.DIRT_PATH) {
                return true;
            }
            var defaultState = block.defaultBlockState();
            if (defaultState.isAir() || !defaultState.getFluidState().isEmpty()) {
                return false;
            }
            Item item = block.asItem();
            return item != null && item != Items.AIR;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Strictly validates and clamps a client-submitted personal preset for safe server execution.
     * Rejects explicitly with a descriptive reason rather than silently stripping invalid blocks.
     */
    public static ValidationResult validatePersonalPreset(PathPreset preset) {
        if (preset == null) {
            return ValidationResult.rejected("Preset cannot be null.");
        }
        if (preset.id() == null) {
            return ValidationResult.rejected("Preset ID cannot be null.");
        }
        if (preset.name() == null || preset.name().isBlank()) {
            return ValidationResult.rejected("Preset name cannot be blank.");
        }
        String cleanName = preset.name().trim();
        if (cleanName.length() > MAX_NAME_LENGTH) {
            return ValidationResult.rejected("Preset name exceeds " + MAX_NAME_LENGTH + " characters.");
        }

        String cleanTag = preset.replaceableTag() != null ? preset.replaceableTag().trim() : "";
        if (!isSafeReplaceableTag(cleanTag)) {
            return ValidationResult.rejected("Replaceable tag '" + cleanTag + "' is not allowed on this server.");
        }

        Identifier fillBlock = preset.fillBlock();
        if (fillBlock == null || !isAllowedPaletteBlock(fillBlock)) {
            return ValidationResult.rejected("Fill block '" + fillBlock + "' is not allowed on this server.");
        }

        if (Double.isNaN(preset.noiseScale()) || Double.isInfinite(preset.noiseScale())) {
            return ValidationResult.rejected("Invalid noise scale.");
        }
        if (Double.isNaN(preset.edgeJitter()) || Double.isInfinite(preset.edgeJitter())) {
            return ValidationResult.rejected("Invalid edge jitter.");
        }

        List<PaletteEntry> rawPalette = preset.palette();
        if (rawPalette == null || rawPalette.isEmpty()) {
            return ValidationResult.rejected("Preset palette cannot be empty.");
        }
        if (rawPalette.size() > MAX_PALETTE_ENTRIES) {
            return ValidationResult.rejected("Preset palette exceeds maximum of " + MAX_PALETTE_ENTRIES + " entries.");
        }

        List<PaletteEntry> sanitizedPalette = new ArrayList<>(rawPalette.size());
        for (PaletteEntry entry : rawPalette) {
            if (entry == null || entry.blockId() == null) {
                return ValidationResult.rejected("Palette contains a null block entry.");
            }
            if (!isAllowedPaletteBlock(entry.blockId())) {
                return ValidationResult.rejected("Block '" + entry.blockId() + "' is not allowed or not installed on this server.");
            }
            if (Double.isNaN(entry.weight()) || Double.isInfinite(entry.weight()) || entry.weight() <= 0.0) {
                return ValidationResult.rejected("Palette block '" + entry.blockId() + "' has an invalid weight.");
            }
            PlacementZone zone = entry.zone() != null ? entry.zone() : PlacementZone.ANY;
            double clampedWeight = Math.clamp(entry.weight(), MIN_PALETTE_WEIGHT, MAX_PALETTE_WEIGHT);
            sanitizedPalette.add(new PaletteEntry(entry.blockId(), clampedWeight, zone));
        }

        String rawTranslationKey = preset.translationKey() != null ? preset.translationKey().trim() : "";
        String cleanTranslationKey = rawTranslationKey.length() > MAX_TRANSLATION_KEY_LENGTH
                ? rawTranslationKey.substring(0, MAX_TRANSLATION_KEY_LENGTH)
                : rawTranslationKey;

        double clampedNoise = Math.clamp(preset.noiseScale(), MIN_NOISE_SCALE, MAX_NOISE_SCALE);
        double clampedJitter = Math.clamp(preset.edgeJitter(), 0.0, 1.0);
        int clampedRadius = Math.clamp(preset.defaultRadius(), PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS);

        PathPreset sanitized = new PathPreset(
                preset.id(),
                PathPreset.CURRENT_FORMAT_VERSION,
                cleanName,
                cleanTranslationKey,
                preset.seed(),
                clampedRadius,
                clampedNoise,
                clampedJitter,
                cleanTag,
                fillBlock,
                preset.terraformSteepSections(),
                preset.clearFoliage(),
                sanitizedPalette
        );
        return ValidationResult.ok(sanitized);
    }
}
