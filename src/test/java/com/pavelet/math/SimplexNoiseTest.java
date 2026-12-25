package com.pavelet.math;

import com.pavelet.core.math.SimplexNoiseHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SimplexNoiseTest {

    record PaletteEntry(String name, double weight) {}

    @Test
    @DisplayName("sampleNoise returns values in [0.0, 1.0)")
    void testSampleNoiseRange() {
        long seed = 123456789L;
        double scale = 0.05;

        for (int x = -50; x <= 50; x++) {
            for (int z = -50; z <= 50; z++) {
                double val = SimplexNoiseHelper.sampleNoise(x, z, seed, scale);
                assertThat(val)
                        .as("Noise at (%d, %d) must be in [0.0, 1.0)", x, z)
                        .isGreaterThanOrEqualTo(0.0)
                        .isLessThan(1.0);
            }
        }
    }

    @Test
    @DisplayName("sampleNoise is strictly deterministic for identical coordinates and seed")
    void testSampleNoiseDeterminism() {
        long seed = 987654321L;
        double scale = 0.08;

        for (int i = 0; i < 20; i++) {
            double val1 = SimplexNoiseHelper.sampleNoise(15.5, -42.75, seed, scale);
            double val2 = SimplexNoiseHelper.sampleNoise(15.5, -42.75, seed, scale);
            assertThat(val1).isEqualTo(val2);
        }
    }

    @Test
    @DisplayName("Different seeds produce different noise distributions")
    void testSampleNoiseDifferentSeeds() {
        double val1 = SimplexNoiseHelper.sampleNoise(10.0, 20.0, 111L, 0.05);
        double val2 = SimplexNoiseHelper.sampleNoise(10.0, 20.0, 222L, 0.05);
        assertThat(val1).isNotEqualTo(val2);
    }

    @ParameterizedTest
    @CsvSource({
            "0.0, Stone",
            "0.49, Stone",
            "0.50, Cobblestone",
            "0.79, Cobblestone",
            "0.80, Gravel",
            "0.99, Gravel"
    })
    @DisplayName("selectPaletteEntry picks correct entry based on normalized cumulative weight distribution")
    void testSelectPaletteEntryDistribution(double noiseValue, String expectedName) {
        List<PaletteEntry> palette = List.of(
                new PaletteEntry("Stone", 50.0),
                new PaletteEntry("Cobblestone", 30.0),
                new PaletteEntry("Gravel", 20.0)
        );

        PaletteEntry selected = SimplexNoiseHelper.selectPaletteEntry(
                noiseValue,
                palette,
                PaletteEntry::weight
        );

        assertThat(selected).isNotNull();
        assertThat(selected.name()).isEqualTo(expectedName);
    }

    @Test
    @DisplayName("selectPaletteEntry handles single entry palette")
    void testSelectPaletteEntrySingle() {
        List<PaletteEntry> palette = List.of(new PaletteEntry("OnlyOne", 10.0));
        PaletteEntry selected = SimplexNoiseHelper.selectPaletteEntry(
                0.75,
                palette,
                PaletteEntry::weight
        );
        assertThat(selected.name()).isEqualTo("OnlyOne");
    }

    @Test
    @DisplayName("selectPaletteEntry throws exception for empty list")
    void testSelectPaletteEntryEmptyThrows() {
        assertThatThrownBy(() -> SimplexNoiseHelper.selectPaletteEntry(0.5, List.of(), PaletteEntry::weight))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("selectPaletteEntry returns first entry gracefully when all weights are zero")
    void testSelectPaletteEntryZeroWeightFallback() {
        List<PaletteEntry> zeroWeightList = List.of(
                new PaletteEntry("Zero1", 0.0),
                new PaletteEntry("Zero2", 0.0)
        );
        PaletteEntry entry = SimplexNoiseHelper.selectPaletteEntry(0.5, zeroWeightList, PaletteEntry::weight);
        assertThat(entry.name()).isEqualTo("Zero1");
    }

    @Test
    @DisplayName("sampleUniformNoise is deterministic, strictly in [0.0, 1.0), and monotonic with raw noise")
    void testSampleUniformNoiseContract() {
        long seed = 42L;
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                double u1 = SimplexNoiseHelper.sampleUniformNoise(x, z, seed, 0.15);
                double u2 = SimplexNoiseHelper.sampleUniformNoise(x, z, seed, 0.15);
                assertThat(u1)
                        .isGreaterThanOrEqualTo(0.0)
                        .isLessThan(1.0)
                        .isEqualTo(u2);
            }
        }

        double prev = -1.0;
        for (int i = -100; i <= 100; i++) {
            double raw = i * 0.01;
            double mapped = SimplexNoiseHelper.equalizeRawNoiseToUniform(raw);
            assertThat(mapped).isGreaterThanOrEqualTo(prev);
            prev = mapped;
        }

        // Extreme / non-finite values degrade safely without throwing
        assertThat(SimplexNoiseHelper.equalizeRawNoiseToUniform(Double.NaN)).isEqualTo(0.5);
        assertThat(SimplexNoiseHelper.equalizeRawNoiseToUniform(Double.NEGATIVE_INFINITY)).isEqualTo(0.0);
        assertThat(SimplexNoiseHelper.equalizeRawNoiseToUniform(Double.POSITIVE_INFINITY))
                .isGreaterThan(0.9999)
                .isLessThan(1.0);
    }

    @ParameterizedTest
    @CsvSource({
            "42, 0.15",
            "101, 0.12",
            "9999, 0.45"
    })
    @DisplayName("sampleUniformNoise distributes samples evenly across all deciles including outer tails")
    void testSampleUniformNoiseDecileBalance(long seed, double scale) {
        int[] bins = new int[10];
        int total = 0;
        for (int x = -100; x < 100; x++) {
            for (int z = -100; z < 100; z++) {
                double u = SimplexNoiseHelper.sampleUniformNoise(x, z, seed, scale);
                int bin = Math.min(9, (int) (u * 10.0));
                bins[bin]++;
                total++;
            }
        }

        for (int b = 0; b < 10; b++) {
            double share = (double) bins[b] / total;
            assertThat(share)
                    .as("Decile %d share for seed=%d scale=%.2f must be well-balanced (actual=%.4f)", b, seed, scale, share)
                    .isBetween(0.080, 0.120);
        }
    }
}
