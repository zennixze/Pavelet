package com.pavelet.server.history;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;

/**
 * Immutable snapshot of a single block's state before and after path construction.
 */
public record BlockChangeSnapshot(BlockPos pos, BlockState beforeState, BlockState afterState) {

    public BlockChangeSnapshot {
        Objects.requireNonNull(pos, "pos must not be null");
        Objects.requireNonNull(beforeState, "beforeState must not be null");
        Objects.requireNonNull(afterState, "afterState must not be null");
        pos = pos.immutable();
    }
}
