package com.pavelet.core.math;

/**
 * Discrete 2D block column coordinates (X, Z) in the Minecraft world grid.
 */
public record ColumnPos(int x, int z) implements Comparable<ColumnPos> {

    @Override
    public int compareTo(ColumnPos other) {
        int cmp = Integer.compare(this.x, other.x);
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(this.z, other.z);
    }
}
