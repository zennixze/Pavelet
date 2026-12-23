package com.pavelet.core.math;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Centripetal / Uniform Catmull-Rom cubic spline interpolation engine.
 * Computes smooth continuous 3D trajectories through ordered control waypoints.
 */
public final class CatmullRomSpline {

    private final List<Point3d> controlPoints;
    private final List<Point3d> extendedPoints;
    private final int segmentCount;

    /**
     * Constructs a Catmull-Rom spline through the provided waypoints.
     *
     * @param waypoints Ordered list of control points (minimum 2 points)
     */
    public CatmullRomSpline(List<Point3d> waypoints) {
        if (waypoints == null || waypoints.size() < 2) {
            throw new IllegalArgumentException("CatmullRomSpline requires at least 2 control points");
        }

        this.controlPoints = List.copyOf(waypoints);
        this.segmentCount = controlPoints.size() - 1;

        int n = controlPoints.size();
        Point3d p0 = controlPoints.get(0);
        Point3d p1 = controlPoints.get(1);
        Point3d pn1 = controlPoints.get(n - 1);
        Point3d pn2 = controlPoints.get(n - 2);

        // Phantom boundary points: P_{-1} = 2P_0 - P_1, P_n = 2P_{n-1} - P_{n-2}
        Point3d pMinus1 = p0.multiply(2.0).subtract(p1);
        Point3d pN = pn1.multiply(2.0).subtract(pn2);

        List<Point3d> extended = new ArrayList<>(n + 2);
        extended.add(pMinus1);
        extended.addAll(controlPoints);
        extended.add(pN);
        this.extendedPoints = Collections.unmodifiableList(extended);
    }

    /**
     * Returns the total number of curve segments between waypoints.
     *
     * @return Number of segments (waypoints.size() - 1)
     */
    public int getSegmentCount() {
        return segmentCount;
    }

    /**
     * Returns the immutable list of original control waypoints.
     *
     * @return List of control points
     */
    public List<Point3d> getControlPoints() {
        return controlPoints;
    }

    /**
     * Evaluates a point along the spline using global parameter globalT in [0.0, segmentCount].
     *
     * @param globalT The global parameter along the spline
     * @return Evaluated 3D coordinate on the spline
     */
    public Point3d evaluate(double globalT) {
        if (Double.isNaN(globalT) || globalT <= 0.0) {
            return evaluateSegment(0, 0.0);
        }
        if (globalT >= (double) segmentCount) {
            return evaluateSegment(segmentCount - 1, 1.0);
        }

        int segmentIndex = (int) Math.floor(globalT);
        segmentIndex = Math.clamp(segmentIndex, 0, segmentCount - 1);
        double localT = globalT - segmentIndex;

        return evaluateSegment(segmentIndex, localT);
    }

    /**
     * Evaluates a specific segment of the spline using local parameter t in [0.0, 1.0].
     *
     * @param segmentIndex Index of the segment (0 to segmentCount - 1)
     * @param localT       Local interpolation parameter in [0.0, 1.0]
     * @return Evaluated 3D coordinate on the spline
     */
    public Point3d evaluateSegment(int segmentIndex, double localT) {
        if (segmentIndex < 0 || segmentIndex >= segmentCount) {
            throw new IndexOutOfBoundsException("Segment index out of range: " + segmentIndex);
        }

        double t = Math.clamp(localT, 0.0, 1.0);
        double t2 = t * t;
        double t3 = t2 * t;

        // extendedPoints has P_{-1} at 0, P_0 at 1, ..., P_i at (i+1)
        Point3d pPrev = extendedPoints.get(segmentIndex);     // P_{i-1}
        Point3d pCurr = extendedPoints.get(segmentIndex + 1); // P_i
        Point3d pNext = extendedPoints.get(segmentIndex + 2); // P_{i+1}
        Point3d pAfter = extendedPoints.get(segmentIndex + 3); // P_{i+2}

        double x = interpolateComponent(pPrev.x(), pCurr.x(), pNext.x(), pAfter.x(), t, t2, t3);
        double y = interpolateComponent(pPrev.y(), pCurr.y(), pNext.y(), pAfter.y(), t, t2, t3);
        double z = interpolateComponent(pPrev.z(), pCurr.z(), pNext.z(), pAfter.z(), t, t2, t3);

        return new Point3d(x, y, z);
    }

    private static double interpolateComponent(
            double p0,
            double p1,
            double p2,
            double p3,
            double t,
            double t2,
            double t3
    ) {
        double a = 2.0 * p1;
        double b = -p0 + p2;
        double c = 2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3;
        double d = -p0 + 3.0 * p1 - 3.0 * p2 + p3;
        return 0.5 * (a + b * t + c * t2 + d * t3);
    }
}
