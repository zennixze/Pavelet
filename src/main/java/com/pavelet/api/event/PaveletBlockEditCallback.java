package com.pavelet.api.event;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Callback event invoked before Pavelet modifies a block in the world.
 * Allows land claim and grief prevention mods to intercept and cancel block placements.
 */
@FunctionalInterface
public interface PaveletBlockEditCallback {

    Event<PaveletBlockEditCallback> EVENT = EventFactory.createArrayBacked(
            PaveletBlockEditCallback.class,
            callbacks -> (world, player, pos, newState) -> {
                for (PaveletBlockEditCallback callback : callbacks) {
                    InteractionResult result = callback.onBlockEdit(world, player, pos, newState);
                    if (result != InteractionResult.PASS) {
                        return result;
                    }
                }
                return InteractionResult.PASS;
            }
    );

    /**
     * Called before placing or mutating a block.
     *
     * @param world    the server level where the edit is occurring
     * @param player   the player attempting the edit (may be null)
     * @param pos      the target block position
     * @param newState the block state that will be placed
     * @return {@link InteractionResult#FAIL} to cancel the edit,
     *         {@link InteractionResult#PASS} to continue evaluating other listeners.
     */
    InteractionResult onBlockEdit(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState newState);
}
