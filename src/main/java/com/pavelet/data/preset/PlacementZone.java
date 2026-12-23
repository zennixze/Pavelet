package com.pavelet.data.preset;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * Defines placement zones across the radial cross-section of a path:
 * - ANY: Can appear anywhere across the path (default).
 * - CORE: Appears primarily in the center / inner spine (normalized distance 0.0 to 0.65).
 * - EDGE: Appears on the outer edges / shoulders (normalized distance 0.40 to 1.0).
 * - BORDER: Appears strictly on the outermost boundary (normalized distance 0.70 to 1.0).
 */
public enum PlacementZone implements StringRepresentable {
    ANY(0.0, 1.0),
    CORE(0.0, 0.65),
    EDGE(0.40, 1.0),
    BORDER(0.70, 1.0);

    public static final Codec<PlacementZone> CODEC = StringRepresentable.fromEnum(PlacementZone::values);

    private final double minDistance;
    private final double maxDistance;

    PlacementZone(double minDistance, double maxDistance) {
        this.minDistance = minDistance;
        this.maxDistance = maxDistance;
    }

    /**
     * Checks if this placement zone accepts the given normalized distance [0.0, 1.0].
     *
     * @param normalizedDistance distance from centerline divided by effective radius
     * @return true if distance falls within this zone's range
     */
    public boolean matches(double normalizedDistance) {
        return normalizedDistance >= this.minDistance && normalizedDistance <= this.maxDistance;
    }

    public double getMaxDistance() {
        return maxDistance;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
