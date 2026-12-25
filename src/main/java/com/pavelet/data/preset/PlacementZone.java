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

    /**
     * Returns a smooth radial weight multiplier in [0.0, 1.0] for gradual blending between zones:
     * - ANY stays 1.0 across the full width.
     * - CORE holds 1.0 across [0.00, 0.40], then fades smoothly down to 0.10 at 0.65.
     * - EDGE ramps smoothly from 0.15 at 0.40 to 1.0 at 0.60, holds 1.0 across [0.60, 0.75],
     *   then tapers smoothly down to 0.20 at 1.00 (remaining strictly positive for presets without BORDER).
     * - BORDER ramps smoothly from 0.25 at 0.70 to 1.0 at 0.85, then holds 1.0 across [0.85, 1.00].
     *
     * @param normalizedDistance distance from centerline divided by effective radius
     * @return multiplier in (0.0, 1.0] when {@link #matches(double)} is true, or 0.0 otherwise
     */
    public double weightMultiplier(double normalizedDistance) {
        if (!matches(normalizedDistance)) {
            return 0.0;
        }
        return switch (this) {
            case ANY -> 1.0;
            case CORE -> {
                if (normalizedDistance <= 0.40) {
                    yield 1.0;
                }
                yield lerp(1.0, 0.10, smoothstep((normalizedDistance - 0.40) / 0.25));
            }
            case EDGE -> {
                if (normalizedDistance < 0.60) {
                    yield lerp(0.15, 1.0, smoothstep((normalizedDistance - 0.40) / 0.20));
                }
                if (normalizedDistance <= 0.75) {
                    yield 1.0;
                }
                yield lerp(1.0, 0.20, smoothstep((normalizedDistance - 0.75) / 0.25));
            }
            case BORDER -> {
                if (normalizedDistance < 0.85) {
                    yield lerp(0.25, 1.0, smoothstep((normalizedDistance - 0.70) / 0.15));
                }
                yield 1.0;
            }
        };
    }

    private static double smoothstep(double t) {
        double clamped = Math.clamp(t, 0.0, 1.0);
        return clamped * clamped * (3.0 - 2.0 * clamped);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public double getMaxDistance() {
        return maxDistance;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
