package com.pavelet.core.scanner;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Result of scanning a vertical terrain column for true ground, foliage, and slope classification.
 */
public record ScanResult(
        BlockPos targetGroundPos,
        BlockState currentGroundState,
        List<BlockPos> foliagePositionsToClear,
        boolean isValid,
        boolean isSteepSlope
) {
    public ScanResult {
        foliagePositionsToClear = foliagePositionsToClear != null ? List.copyOf(foliagePositionsToClear) : List.of();
    }

    /**
     * Creates a valid scan result.
     */
    public static ScanResult valid(
            BlockPos targetGroundPos,
            BlockState currentGroundState,
            List<BlockPos> foliagePositionsToClear,
            boolean isSteepSlope
    ) {
        return new ScanResult(targetGroundPos, currentGroundState, foliagePositionsToClear, true, isSteepSlope);
    }

    /**
     * Creates a rejected scan result with no position.
     */
    public static ScanResult rejected() {
        return new ScanResult(null, null, List.of(), false, false);
    }

    /**
     * Creates a rejected scan result with an unreplaceable position.
     */
    public static ScanResult rejected(BlockPos targetGroundPos) {
        return new ScanResult(targetGroundPos, null, List.of(), false, false);
    }
}
