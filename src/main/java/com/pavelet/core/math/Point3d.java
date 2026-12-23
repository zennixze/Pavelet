package com.pavelet.core.math;

/**
 * Immutable 3D Cartesian point and vector helper.
 */
public record Point3d(double x, double y, double z) {

    public double distanceTo(Point3d other) {
        double dx = this.x - other.x;
        double dy = this.y - other.y;
        double dz = this.z - other.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public Point3d subtract(Point3d other) {
        return new Point3d(this.x - other.x, this.y - other.y, this.z - other.z);
    }

    public Point3d multiply(double scalar) {
        return new Point3d(this.x * scalar, this.y * scalar, this.z * scalar);
    }
}
