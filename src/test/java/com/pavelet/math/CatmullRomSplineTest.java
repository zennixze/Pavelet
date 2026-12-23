package com.pavelet.math;

import com.pavelet.core.math.CatmullRomSpline;
import com.pavelet.core.math.Point3d;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

class CatmullRomSplineTest {

    private static final double EPSILON = 1e-6;

    @Test
    @DisplayName("Spline construction requires at least 2 points")
    void testConstructorValidation() {
        assertThatThrownBy(() -> new CatmullRomSpline(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CatmullRomSpline(List.of(new Point3d(0, 0, 0))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Two point spline interpolates linearly between endpoints")
    void testTwoPointSpline() {
        Point3d p0 = new Point3d(0, 64, 0);
        Point3d p1 = new Point3d(10, 64, 0);
        CatmullRomSpline spline = new CatmullRomSpline(List.of(p0, p1));

        assertThat(spline.getSegmentCount()).isEqualTo(1);
        assertThat(spline.getControlPoints()).containsExactly(p0, p1);

        // At t=0, must exactly equal p0
        Point3d start = spline.evaluate(0.0);
        assertThat(start.x()).isCloseTo(0.0, offset(EPSILON));
        assertThat(start.y()).isCloseTo(64.0, offset(EPSILON));
        assertThat(start.z()).isCloseTo(0.0, offset(EPSILON));

        // At t=0.5, midpoint
        Point3d mid = spline.evaluate(0.5);
        assertThat(mid.x()).isCloseTo(5.0, offset(EPSILON));
        assertThat(mid.y()).isCloseTo(64.0, offset(EPSILON));
        assertThat(mid.z()).isCloseTo(0.0, offset(EPSILON));

        // At t=1.0, must exactly equal p1
        Point3d end = spline.evaluate(1.0);
        assertThat(end.x()).isCloseTo(10.0, offset(EPSILON));
        assertThat(end.y()).isCloseTo(64.0, offset(EPSILON));
        assertThat(end.z()).isCloseTo(0.0, offset(EPSILON));
    }

    @Test
    @DisplayName("Multi-point spline passes exactly through all control points at integer globalT")
    void testMultiPointControlPassThrough() {
        List<Point3d> points = List.of(
                new Point3d(0, 64, 0),
                new Point3d(10, 70, 5),
                new Point3d(20, 68, 15),
                new Point3d(30, 64, 10),
                new Point3d(40, 60, 0)
        );

        CatmullRomSpline spline = new CatmullRomSpline(points);
        assertThat(spline.getSegmentCount()).isEqualTo(4);

        for (int i = 0; i < points.size(); i++) {
            Point3d expected = points.get(i);
            Point3d evaluated = spline.evaluate((double) i);

            assertThat(evaluated.x()).as("X at control point %d", i).isCloseTo(expected.x(), offset(EPSILON));
            assertThat(evaluated.y()).as("Y at control point %d", i).isCloseTo(expected.y(), offset(EPSILON));
            assertThat(evaluated.z()).as("Z at control point %d", i).isCloseTo(expected.z(), offset(EPSILON));
        }
    }

    @Test
    @DisplayName("Collinear waypoints produce straight line interpolation")
    void testCollinearWaypoints() {
        List<Point3d> points = List.of(
                new Point3d(0, 0, 0),
                new Point3d(10, 10, 10),
                new Point3d(20, 20, 20),
                new Point3d(30, 30, 30)
        );

        CatmullRomSpline spline = new CatmullRomSpline(points);

        for (double t = 0.0; t <= 3.0; t += 0.25) {
            Point3d p = spline.evaluate(t);
            double expected = t * 10.0;
            assertThat(p.x()).isCloseTo(expected, offset(EPSILON));
            assertThat(p.y()).isCloseTo(expected, offset(EPSILON));
            assertThat(p.z()).isCloseTo(expected, offset(EPSILON));
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {-5.0, -0.1, 4.1, 100.0})
    @DisplayName("Evaluating globalT out of bounds is clamped safely")
    void testClampingOutOfBounds(double outOfBoundsT) {
        List<Point3d> points = List.of(
                new Point3d(0, 0, 0),
                new Point3d(10, 0, 0),
                new Point3d(20, 0, 0)
        );
        CatmullRomSpline spline = new CatmullRomSpline(points);

        Point3d evaluated = spline.evaluate(outOfBoundsT);
        assertThat(evaluated).isNotNull();
        if (outOfBoundsT < 0.0) {
            assertThat(evaluated.x()).isCloseTo(0.0, offset(EPSILON));
        } else {
            assertThat(evaluated.x()).isCloseTo(20.0, offset(EPSILON));
        }
    }
}
