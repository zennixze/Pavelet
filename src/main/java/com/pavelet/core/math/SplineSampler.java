package com.pavelet.core.math;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arc-length parameterization, constant-velocity sampling, and spatial stamping engine for splines.
 */
public final class SplineSampler {

    private static final int DEFAULT_STEPS_PER_SEGMENT = 128;
    private static final double EPSILON = 1e-4;

    private final CatmullRomSpline spline;
    private final double[] cumulativeDistances;
    private final double[] globalTTable;
    private final double totalArcLength;

    /**
     * Constructs a SplineSampler and precomputes the arc-length lookup table.
     *
     * @param spline The Catmull-Rom spline to sample
     */
    public SplineSampler(CatmullRomSpline spline) {
        if (spline == null) {
            throw new IllegalArgumentException("Spline cannot be null");
        }

        this.spline = spline;
        int segmentCount = spline.getSegmentCount();
        int totalSteps = segmentCount * DEFAULT_STEPS_PER_SEGMENT;

        this.cumulativeDistances = new double[totalSteps + 1];
        this.globalTTable = new double[totalSteps + 1];

        this.cumulativeDistances[0] = 0.0;
        this.globalTTable[0] = 0.0;

        Point3d prevPoint = spline.evaluate(0.0);
        double runningDistance = 0.0;

        for (int step = 1; step <= totalSteps; step++) {
            double globalT = (double) step * segmentCount / (double) totalSteps;
            Point3d currentPoint = spline.evaluate(globalT);
            runningDistance += prevPoint.distanceTo(currentPoint);

            this.cumulativeDistances[step] = runningDistance;
            this.globalTTable[step] = globalT;
            prevPoint = currentPoint;
        }

        this.totalArcLength = runningDistance;
    }

    /**
     * Returns the total arc-length distance of the spline curve.
     *
     * @return Total length in Euclidean units
     */
    public double getTotalArcLength() {
        return totalArcLength;
    }

    /**
     * Evaluates a point along the spline at a specific accumulated arc-length distance.
     *
     * @param distance Target arc-length distance along the curve
     * @return Point coordinate along the curve
     */
    public Point3d sampleAtDistance(double distance) {
        if (Double.isNaN(distance) || distance <= 0.0 || totalArcLength <= 0.0) {
            return spline.evaluate(0.0);
        }
        if (distance >= totalArcLength) {
            return spline.evaluate(spline.getSegmentCount());
        }

        int index = Arrays.binarySearch(cumulativeDistances, distance);
        if (index >= 0) {
            return spline.evaluate(globalTTable[index]);
        }

        int insertionPoint = -index - 1;
        int lowerIndex = Math.max(0, insertionPoint - 1);
        int upperIndex = Math.min(cumulativeDistances.length - 1, insertionPoint);

        double d0 = cumulativeDistances[lowerIndex];
        double d1 = cumulativeDistances[upperIndex];
        double t0 = globalTTable[lowerIndex];
        double t1 = globalTTable[upperIndex];

        double alpha = (d1 > d0) ? (distance - d0) / (d1 - d0) : 0.0;
        double interpolatedT = t0 + alpha * (t1 - t0);

        return spline.evaluate(interpolatedT);
    }

    /**
     * Generates a sequence of points spaced equidistantly along the curve.
     *
     * @param stepDistance Step distance between consecutive samples
     * @return List of sampled 3D points
     */
    public List<Point3d> sampleEquidistant(double stepDistance) {
        if (stepDistance <= 0.0 || Double.isNaN(stepDistance)) {
            throw new IllegalArgumentException("stepDistance must be strictly positive");
        }

        List<Point3d> result = new ArrayList<>();
        if (totalArcLength <= 0.0) {
            result.add(spline.evaluate(0.0));
            return Collections.unmodifiableList(result);
        }

        double currentDistance = 0.0;
        while (currentDistance <= totalArcLength + EPSILON) {
            result.add(sampleAtDistance(currentDistance));
            currentDistance += stepDistance;
        }

        // If the end of curve was not reached within threshold, append end point
        double lastSampledDistance = currentDistance - stepDistance;
        if (totalArcLength - lastSampledDistance > EPSILON) {
            result.add(sampleAtDistance(totalArcLength));
        }

        return Collections.unmodifiableList(result);
    }

    /**
     * Discretizes a circular disc stamp around a 3D center point into a set of 2D column coordinates.
     *
     * @param center The center point of the disc
     * @param radius The radius of the disc
     * @return Set of unique grid column coordinates within the radius
     */
    public static Set<ColumnPos> stampDisc(Point3d center, double radius) {
        return stampDiscWithDistances(center, radius).keySet();
    }

    /**
     * Discretizes a circular disc stamp around a 3D center point, returning a map of column coordinates
     * to their Euclidean distances from the center point.
     *
     * @param center The center point of the disc
     * @param radius The radius of the disc
     * @return Map of ColumnPos to Euclidean distance
     */
    public static Map<ColumnPos, Double> stampDiscWithDistances(Point3d center, double radius) {
        if (center == null) {
            throw new IllegalArgumentException("Center point cannot be null");
        }
        if (radius < 0.0 || Double.isNaN(radius)) {
            throw new IllegalArgumentException("Radius cannot be negative");
        }

        Map<ColumnPos, Double> columns = new LinkedHashMap<>();
        int minX = (int) Math.floor(center.x() - radius);
        int maxX = (int) Math.ceil(center.x() + radius);
        int minZ = (int) Math.floor(center.z() - radius);
        int maxZ = (int) Math.ceil(center.z() + radius);

        double radiusSquared = radius * radius + 1e-9;

        for (int x = minX; x <= maxX; x++) {
            double dx = (x + 0.5) - center.x();
            double dx2 = dx * dx;

            for (int z = minZ; z <= maxZ; z++) {
                double dz = (z + 0.5) - center.z();
                double distSq = dx2 + dz * dz;
                if (distSq <= radiusSquared) {
                    columns.put(new ColumnPos(x, z), Math.sqrt(distSq));
                }
            }
        }

        return Collections.unmodifiableMap(columns);
    }
}
