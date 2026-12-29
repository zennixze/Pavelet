package com.pavelet.data.preset;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.pavelet.core.math.SimplexNoiseHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Objects;

/**
 * Defines a complete path preset configuration including palette, noise settings, replacement rules,
 * and organic edge jitter settings.
 */
public record PathPreset(
        Identifier id,
        int formatVersion,
        String name,
        String translationKey,
        long seed,
        int defaultRadius,
        double noiseScale,
        double edgeJitter,
        String replaceableTag,
        Identifier fillBlock,
        boolean terraformSteepSections,
        boolean clearFoliage,
        List<PaletteEntry> palette
) {

    public static final int CURRENT_FORMAT_VERSION = 1;
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 5;
    public static final double DEFAULT_EDGE_JITTER = 0.35;

    public static final Codec<PathPreset> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.INT.optionalFieldOf("format_version", CURRENT_FORMAT_VERSION).forGetter(PathPreset::formatVersion),
                    Codec.STRING.fieldOf("name").forGetter(PathPreset::name),
                    Codec.STRING.optionalFieldOf("translation_key", "").forGetter(PathPreset::translationKey),
                    Codec.LONG.optionalFieldOf("seed", 0L).forGetter(PathPreset::seed),
                    Codec.INT.optionalFieldOf("default_radius", 3).forGetter(PathPreset::defaultRadius),
                    Codec.DOUBLE.optionalFieldOf("noise_scale", 0.15).forGetter(PathPreset::noiseScale),
                    Codec.DOUBLE.optionalFieldOf("edge_jitter", DEFAULT_EDGE_JITTER).forGetter(PathPreset::edgeJitter),
                    Codec.STRING.optionalFieldOf("replaceable_tag", "#c:soils").forGetter(PathPreset::replaceableTag),
                    Identifier.CODEC.optionalFieldOf("fill_block", Identifier.fromNamespaceAndPath("minecraft", "dirt")).forGetter(PathPreset::fillBlock),
                    Codec.BOOL.optionalFieldOf("terraform_steep_sections", true).forGetter(PathPreset::terraformSteepSections),
                    Codec.BOOL.optionalFieldOf("clear_foliage", true).forGetter(PathPreset::clearFoliage),
                    PaletteEntry.CODEC.listOf().fieldOf("palette").forGetter(PathPreset::palette)
            ).apply(instance, (formatVersion, name, translationKey, seed, defaultRadius, noiseScale, edgeJitter, replaceableTag, fillBlock, terraformSteepSections, clearFoliage, palette) ->
                    new PathPreset(
                            Identifier.fromNamespaceAndPath("pavelet", "unregistered"),
                            formatVersion,
                            name,
                            translationKey.isEmpty() ? "preset.pavelet.custom" : translationKey,
                            seed,
                            Math.clamp(defaultRadius, MIN_RADIUS, MAX_RADIUS),
                            noiseScale,
                            Math.clamp(edgeJitter, 0.0, 1.0),
                            replaceableTag,
                            fillBlock,
                            terraformSteepSections,
                            clearFoliage,
                            List.copyOf(palette)
                    )
            )
    );

    public PathPreset {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(palette, "palette must not be null");
        if (palette.isEmpty()) {
            throw new IllegalArgumentException("Palette cannot be empty");
        }
        defaultRadius = Math.clamp(defaultRadius, MIN_RADIUS, MAX_RADIUS);
        edgeJitter = Math.clamp(edgeJitter, 0.0, 1.0);
        palette = List.copyOf(palette);
    }

    /**
     * Returns a copy of this preset with the specified identifier.
     */
    public PathPreset withId(Identifier newId) {
        return new PathPreset(
                newId,
                this.formatVersion,
                this.name,
                this.translationKey,
                this.seed,
                this.defaultRadius,
                this.noiseScale,
                this.edgeJitter,
                this.replaceableTag,
                this.fillBlock,
                this.terraformSteepSections,
                this.clearFoliage,
                this.palette
        );
    }

    /**
     * Selects a block identifier from this preset's palette based on normalized noise value and radial distance,
     * weighting matching zone entries with their smooth radial {@link PlacementZone#weightMultiplier(double)}.
     */
    public Identifier selectBlock(double noiseValue, double normalizedDistance) {
        List<PaletteEntry> matching = this.palette.stream()
                .filter(e -> e.zone().matches(normalizedDistance))
                .toList();

        if (matching.isEmpty()) {
            PaletteEntry entry = SimplexNoiseHelper.selectPaletteEntry(noiseValue, this.palette, PaletteEntry::weight);
            return entry.blockId();
        }

        PaletteEntry entry = SimplexNoiseHelper.selectPaletteEntry(
                noiseValue,
                matching,
                e -> e.weight() * e.zone().weightMultiplier(normalizedDistance)
        );
        return entry.blockId();
    }

    /**
     * Checks whether an existing palette block should be preserved from overwrite
     * at a less-central normalized distance. Prevents core-zone erosion when overlapping sample stamps
     * would overwrite inner-zone blocks with outer-zone selections.
     *
     * @param currentBlockId    identifier of the block currently at the position
     * @param newNormalizedDist  normalized distance from the current spline center [0.0, 1.0]
     * @return true if the block should be preserved (skip overwrite)
     */
    public boolean shouldPreservePlacement(Identifier currentBlockId, double newNormalizedDist) {
        for (PaletteEntry entry : palette) {
            if (entry.blockId().equals(currentBlockId)
                    && entry.zone().getMaxDistance() < newNormalizedDist) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if the given block state belongs to this preset's palette.
     */
    public boolean containsBlock(BlockState state) {
        if (state == null) {
            return false;
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        for (PaletteEntry entry : palette) {
            if (entry.blockId().equals(id)) {
                return true;
            }
        }
        return false;
    }
}
