package com.pavelet.core.math;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Deterministic 2D Simplex Noise generator and weighted palette selector.
 */
public final class SimplexNoiseHelper {

    private static final double F2 = 0.5 * (Math.sqrt(3.0) - 1.0);
    private static final double G2 = (3.0 - Math.sqrt(3.0)) / 6.0;
    private static final double MAX_UNIT_OPEN = 0.9999999999999999;

    /**
     * Symmetric empirical CDF knots for {@code |rawNoise|} where {@code rawNoise = 70.0 * (n0 + n1 + n2)}
     * of this 2D Simplex implementation (calibrated over 400k samples, max decile error < 0.15%).
     * Maps the flat-topped, tail-compressed Simplex distribution monotonically to uniform [0.0, 1.0).
     */
    private static final double[] CDF_RAW_KNOTS = {0.0, 0.1583, 0.3148, 0.4668, 0.6193, 0.7395, 0.855, 1.0};
    private static final double[] CDF_PROB_KNOTS = {0.5, 0.60, 0.70, 0.80, 0.90, 0.95, 0.985, 1.0};

    private static final double[][] GRADIENTS_2D = {
            {1, 1}, {-1, 1}, {1, -1}, {-1, -1},
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
    };

    private SimplexNoiseHelper() {
        // Utility class
    }

    /**
     * Samples deterministic 2D Simplex Noise normalized to [0.0, 1.0).
     * Retains the natural center-weighted distribution suitable for smooth meandering and width jitter.
     *
     * @param x          The X coordinate
     * @param z          The Z coordinate
     * @param presetSeed The seed for procedural variation
     * @param scale      The coordinate scale factor
     * @return A double in the range [0.0, 1.0)
     */
    public static double sampleNoise(double x, double z, long presetSeed, double scale) {
        double rawNoise = sampleRawNoise(x, z, presetSeed, scale);
        if (Double.isNaN(rawNoise)) {
            return 0.5;
        }
        double normalized = (rawNoise + 1.0) * 0.5;

        // Clamp strictly to [0.0, 1.0)
        return Math.clamp(normalized, 0.0, MAX_UNIT_OPEN);
    }

    /**
     * Samples deterministic 2D Simplex Noise equalized to a uniform distribution in [0.0, 1.0).
     * Preserves spatial continuity (organic Simplex patches) while removing outer-tail compression
     * so weighted palette slices (including BORDER entries) and linear edge dithering receive their
     * true configured proportions.
     *
     * @param x          The X coordinate
     * @param z          The Z coordinate
     * @param presetSeed The seed for procedural variation
     * @param scale      The coordinate scale factor
     * @return A uniformly distributed double in the range [0.0, 1.0)
     */
    public static double sampleUniformNoise(double x, double z, long presetSeed, double scale) {
        double rawNoise = sampleRawNoise(x, z, presetSeed, scale);
        return equalizeRawNoiseToUniform(rawNoise);
    }

    /**
     * Maps centered Simplex raw noise in [-1.0, 1.0] into a uniform [0.0, 1.0) percentile
     * via strictly monotonic symmetric piecewise-linear CDF interpolation.
     */
    public static double equalizeRawNoiseToUniform(double rawNoise) {
        if (Double.isNaN(rawNoise)) {
            return 0.5;
        }
        if (rawNoise >= 1.0) {
            return MAX_UNIT_OPEN;
        }
        if (rawNoise <= -1.0) {
            return 0.0;
        }
        double absRaw = Math.abs(rawNoise);
        double upperHalfProb = 1.0;
        for (int i = 0; i < CDF_RAW_KNOTS.length - 1; i++) {
            if (absRaw <= CDF_RAW_KNOTS[i + 1]) {
                double t = (absRaw - CDF_RAW_KNOTS[i]) / (CDF_RAW_KNOTS[i + 1] - CDF_RAW_KNOTS[i]);
                upperHalfProb = CDF_PROB_KNOTS[i] + t * (CDF_PROB_KNOTS[i + 1] - CDF_PROB_KNOTS[i]);
                break;
            }
        }
        double uniform = rawNoise >= 0.0 ? upperHalfProb : 1.0 - upperHalfProb;
        return Math.clamp(uniform, 0.0, MAX_UNIT_OPEN);
    }

    private static double sampleRawNoise(double x, double z, long presetSeed, double scale) {
        double scaledX = x * scale;
        double scaledZ = z * scale;

        // Skew input space to determine simplex cell
        double s = (scaledX + scaledZ) * F2;
        int i = fastFloor(scaledX + s);
        int j = fastFloor(scaledZ + s);

        // Unskew cell origin back to (x, z) space
        double t = (i + j) * G2;
        double x0 = scaledX - (i - t);
        double z0 = scaledZ - (j - t);

        // Determine which simplex triangle we are in
        int i1;
        int j1;
        if (x0 > z0) {
            i1 = 1;
            j1 = 0;
        } else {
            i1 = 0;
            j1 = 1;
        }

        // Offsets for middle and last corners
        double x1 = x0 - i1 + G2;
        double z1 = z0 - j1 + G2;
        double x2 = x0 - 1.0 + 2.0 * G2;
        double z2 = z0 - 1.0 + 2.0 * G2;

        // Calculate contribution from three corners
        double n0 = calculateCornerContribution(i, j, presetSeed, x0, z0);
        double n1 = calculateCornerContribution(i + i1, j + j1, presetSeed, x1, z1);
        double n2 = calculateCornerContribution(i + 1, j + 1, presetSeed, x2, z2);

        // Raw noise range is approximately [-1.0, 1.0] when scaled by 70
        return 70.0 * (n0 + n1 + n2);
    }

    private static double calculateCornerContribution(int gi, int gj, long seed, double dx, double dz) {
        double t = 0.5 - dx * dx - dz * dz;
        if (t < 0.0) {
            return 0.0;
        }
        int gradIndex = hash2D(gi, gj, seed) & 7;
        double[] grad = GRADIENTS_2D[gradIndex];
        t *= t;
        return t * t * (grad[0] * dx + grad[1] * dz);
    }

    private static int fastFloor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static int hash2D(int x, int z, long seed) {
        long h = seed ^ (x * 0x45d9f3bL) ^ (z * 0x119de1f3L);
        h = (h ^ (h >>> 16)) * 0x45d9f3bL;
        h = (h ^ (h >>> 16)) * 0x45d9f3bL;
        h = h ^ (h >>> 16);
        return (int) h;
    }

    /**
     * Selects a palette entry based on a normalized noise value [0.0, 1.0) and entry weights.
     *
     * @param noiseValue   The normalized noise value in [0.0, 1.0)
     * @param entries      The list of candidates
     * @param weightGetter Function extracting non-negative weight from an entry
     * @param <T>          Entry type
     * @return Selected entry
     */
    public static <T> T selectPaletteEntry(double noiseValue, List<T> entries, ToDoubleFunction<T> weightGetter) {
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("Palette entries cannot be null or empty");
        }

        double totalWeight = 0.0;
        for (T entry : entries) {
            double weight = weightGetter.applyAsDouble(entry);
            if (weight < 0.0) {
                throw new IllegalArgumentException("Entry weight cannot be negative: " + weight);
            }
            totalWeight += weight;
        }

        if (totalWeight <= 0.0) {
            return entries.get(0);
        }

        double clampedNoise = Math.clamp(noiseValue, 0.0, 0.9999999999999999);
        double target = clampedNoise * totalWeight;
        double cumulative = 0.0;

        for (T entry : entries) {
            cumulative += weightGetter.applyAsDouble(entry);
            if (target < cumulative) {
                return entry;
            }
        }

        return entries.getLast();
    }
}
