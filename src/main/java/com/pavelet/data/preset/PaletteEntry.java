package com.pavelet.data.preset;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * A weighted entry in a path preset palette with radial placement zoning.
 *
 * @param blockId The identifier of the block (e.g. minecraft:dirt_path)
 * @param weight  The selection weight (must be non-negative)
 * @param zone    The radial placement zone (ANY, CORE, EDGE, BORDER)
 */
public record PaletteEntry(Identifier blockId, double weight, PlacementZone zone) {

    public static final Codec<PaletteEntry> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Identifier.CODEC.fieldOf("block").forGetter(PaletteEntry::blockId),
                    Codec.DOUBLE.fieldOf("weight").forGetter(PaletteEntry::weight),
                    PlacementZone.CODEC.optionalFieldOf("zone", PlacementZone.ANY).forGetter(PaletteEntry::zone)
            ).apply(instance, PaletteEntry::new)
    );

    public PaletteEntry(Identifier blockId, double weight) {
        this(blockId, weight, PlacementZone.ANY);
    }

    public PaletteEntry {
        Objects.requireNonNull(blockId, "blockId must not be null");
        if (weight < 0.0) {
            throw new IllegalArgumentException("Weight cannot be negative: " + weight);
        }
        if (zone == null) {
            zone = PlacementZone.ANY;
        }
    }
}
