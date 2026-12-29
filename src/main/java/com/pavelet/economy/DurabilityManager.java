package com.pavelet.economy;

import com.pavelet.config.PaveletConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Manages tool durability wear and zero-waste mutation idempotency for Pavelet operations.
 */
public final class DurabilityManager {

    private DurabilityManager() {
        // Utility class
    }

    /**
     * Determines whether a block at the target position needs to be modified.
     * Implements zero-waste idempotency: returns false if currentState is identical to targetState.
     *
     * @param currentState the existing block state in the world
     * @param targetState  the desired new block state
     * @return true if the block must be updated; false if already matching (0 materials & 0 durability consumed)
     */
    public static boolean shouldMutate(BlockState currentState, BlockState targetState) {
        if (currentState == null && targetState == null) {
            return false;
        }
        if (currentState == null || targetState == null) {
            return true;
        }
        return !currentState.equals(targetState);
    }

    /**
     * Applies durability wear to the active tool if the player is in survival mode.
     *
     * @param player       the server player performing the operation (may be null)
     * @param toolStack    the tool item stack to damage
     * @param damageAmount amount of durability to consume
     * @param isCreative   whether creative mode bypass applies
     */
    public static void applyToolDamage(ServerPlayer player, ItemStack toolStack, int damageAmount, boolean isCreative) {
        if (toolStack == null || toolStack.isEmpty() || damageAmount <= 0) {
            return;
        }
        if (isCreative || (player != null && (player.isCreative() || player.getAbilities().instabuild))) {
            return;
        }
        if (!toolStack.isDamageableItem()) {
            return;
        }
        if (!PaveletConfig.getInstance().consumeToolDurability) {
            return;
        }

        if (player != null) {
            toolStack.hurtAndBreak(damageAmount, player, EquipmentSlot.MAINHAND);
        } else {
            int newDamage = toolStack.getDamageValue() + damageAmount;
            toolStack.setDamageValue(newDamage);
        }
    }

    /**
     * Overload to support generic {@link Player} instances.
     *
     * @param player       the player performing the operation (may be null)
     * @param toolStack    the tool item stack to damage
     * @param damageAmount amount of durability to consume
     * @param isCreative   whether creative mode bypass applies
     */
    public static void applyToolDamage(Player player, ItemStack toolStack, int damageAmount, boolean isCreative) {
        if (player instanceof ServerPlayer serverPlayer) {
            applyToolDamage(serverPlayer, toolStack, damageAmount, isCreative);
        } else {
            applyToolDamage((ServerPlayer) null, toolStack, damageAmount, isCreative);
        }
    }
}
