package com.pavelet.math;

import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.ColumnPos;
import com.pavelet.core.math.Point3d;
import com.pavelet.core.math.SplineSampler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

class SplineSamplerTest {

    private static final double EPSILON = 1e-3;

    @Test
    @DisplayName("Straight line spline arc length matches exact Euclidean distance")
    void testArcLengthStraightLine() {
        CatmullRomSpline spline = new CatmullRomSpline(List.of(
                new Point3d(0, 64, 0),
                new Point3d(100, 64, 0)
        ));

        SplineSampler sampler = new SplineSampler(spline);
        assertThat(sampler.getTotalArcLength()).isCloseTo(100.0, offset(EPSILON));
    }

    @Test
    @DisplayName("Curved spline arc length is greater than Euclidean direct distance")
    void testArcLengthCurve() {
        CatmullRomSpline spline = new CatmullRomSpline(List.of(
                new Point3d(0, 64, 0),
                new Point3d(20, 64, 30),
                new Point3d(40, 64, 0)
        ));

        SplineSampler sampler = new SplineSampler(spline);
        double totalLength = sampler.getTotalArcLength();
        double directDistance = new Point3d(0, 64, 0).distanceTo(new Point3d(40, 64, 0));

        assertThat(totalLength).isGreaterThan(directDistance);
    }

    @Test
    @DisplayName("sampleAtDistance samples with constant velocity along straight line")
    void testSampleAtDistance() {
        CatmullRomSpline spline = new CatmullRomSpline(List.of(
                new Point3d(0, 64, 0),
                new Point3d(100, 64, 0)
        ));

        SplineSampler sampler = new SplineSampler(spline);

        Point3d p25 = sampler.sampleAtDistance(25.0);
        assertThat(p25.x()).isCloseTo(25.0, offset(EPSILON));
        assertThat(p25.y()).isCloseTo(64.0, offset(EPSILON));
        assertThat(p25.z()).isCloseTo(0.0, offset(EPSILON));

        Point3d p50 = sampler.sampleAtDistance(50.0);
        assertThat(p50.x()).isCloseTo(50.0, offset(EPSILON));

        Point3d p75 = sampler.sampleAtDistance(75.0);
        assertThat(p75.x()).isCloseTo(75.0, offset(EPSILON));
    }

    @Test
    @DisplayName("sampleEquidistant generates points at regular arc-length intervals")
    void testSampleEquidistant() {
        CatmullRomSpline spline = new CatmullRomSpline(List.of(
                new Point3d(0, 64, 0),
                new Point3d(100, 64, 0)
        ));

        SplineSampler sampler = new SplineSampler(spline);
        List<Point3d> points = sampler.sampleEquidistant(10.0);

        assertThat(points).hasSize(11);
        for (int i = 0; i < points.size(); i++) {
            assertThat(points.get(i).x()).isCloseTo(i * 10.0, offset(EPSILON));
        }

        // Verify distance between consecutive samples is stepDistance
        for (int i = 0; i < points.size() - 1; i++) {
            double dist = points.get(i).distanceTo(points.get(i + 1));
            assertThat(dist).isCloseTo(10.0, offset(EPSILON));
        }
    }

    @Test
    @DisplayName("stampDisc returns correct discrete integer grid columns within radius")
    void testStampDisc() {
        Point3d center = new Point3d(0.5, 64.0, 0.5);

        // Radius 0.0 stamps only center column (0, 0)
        Set<ColumnPos> stamp0 = SplineSampler.stampDisc(center, 0.0);
        assertThat(stamp0).containsExactly(new ColumnPos(0, 0));

        // Radius 1.5 stamps 9 columns: (0,0), (±1,0), (0,±1), (±1,±1)
        Set<ColumnPos> stamp15 = SplineSampler.stampDisc(center, 1.5);
        assertThat(stamp15).contains(
                new ColumnPos(0, 0),
                new ColumnPos(1, 0),
                new ColumnPos(-1, 0),
                new ColumnPos(0, 1),
                new ColumnPos(0, -1),
                new ColumnPos(1, 1),
                new ColumnPos(1, -1),
                new ColumnPos(-1, 1),
                new ColumnPos(-1, -1)
        );
        assertThat(stamp15).doesNotContain(
                new ColumnPos(2, 0),
                new ColumnPos(0, 2),
                new ColumnPos(-2, 0),
                new ColumnPos(0, -2)
        );
    }

    @Test
    @DisplayName("Invalid arguments throw proper exceptions")
    void testInvalidArguments() {
        CatmullRomSpline spline = new CatmullRomSpline(List.of(
                new Point3d(0, 0, 0),
                new Point3d(10, 0, 0)
        ));
        SplineSampler sampler = new SplineSampler(spline);

        assertThatThrownBy(() -> sampler.sampleEquidistant(0.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sampler.sampleEquidistant(-5.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SplineSampler.stampDisc(new Point3d(0, 0, 0), -1.0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SplineSampler(null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
