package com.pavelet.client.interaction;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Map;
import java.util.Random;
import java.util.function.Function;

/**
 * Handles smart hotbar auto-focus for unbuilt planned blocks strictly inside
 * locked Blueprint Mode stencils (Vanilla / non-Pavelet servers).
 * Never hijacks the player's hotbar in FULL_SERVER mode or while plotting unlocked waypoints.
 */
public final class BlueprintAutoPickHandler {

    private static final Random RANDOM = new Random();
    private static final long BASE_COOLDOWN_MS = 150L;
    private static final long JITTER_MS = 50L;
    private static long lastSlotSwitchTime = 0L;
    private static long currentCooldownMs = BASE_COOLDOWN_MS;

    private BlueprintAutoPickHandler() {}

    public static void resetCooldown() {
        lastSlotSwitchTime = 0L;
        currentCooldownMs = BASE_COOLDOWN_MS;
    }

    public static long getLastSlotSwitchTime() {
        return lastSlotSwitchTime;
    }

    public static long getCurrentCooldownMs() {
        return currentCooldownMs;
    }

    public static void setLastSlotSwitchTime(long time) {
        lastSlotSwitchTime = time;
    }

    public static void setCurrentCooldownMs(long cooldownMs) {
        currentCooldownMs = cooldownMs;
    }

    /**
     * Pure gate determining whether Blueprint Auto-Pick is allowed to run.
     * Restricted strictly to BLUEPRINT_MODE with a locked stencil so it never interferes
     * with FULL_SERVER gameplay or waypoint plotting.
     */
    public static boolean shouldAutoPickRun(
            boolean enableConfig,
            boolean isBlueprintMode,
            boolean stencilLocked,
            int waypointCount,
            boolean paveletEnabled
    ) {
        return shouldAutoPickRun(enableConfig, isBlueprintMode, stencilLocked, waypointCount, paveletEnabled, false);
    }

    /**
     * Pure gate including sneaking pause so holding Shift (e.g. Shift+RMB to unlock stencil)
     * never has the player's bound tool snatched away before clicking.
     */
    public static boolean shouldAutoPickRun(
            boolean enableConfig,
            boolean isBlueprintMode,
            boolean stencilLocked,
            int waypointCount,
            boolean paveletEnabled,
            boolean isSneaking
    ) {
        return enableConfig && isBlueprintMode && stencilLocked && waypointCount >= 2 && paveletEnabled && !isSneaking;
    }

    public static void onClientTick(Minecraft client) {
        if (client == null) {
            return;
        }
        if (client.player == null || client.level == null) {
            return;
        }
        if (!ClientInteractionHandler.canUseClientInteraction(client.player) || !client.player.mayBuild()) {
            return;
        }

        ClientWaypointSession session = ClientWaypointSession.getInstance();
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        boolean enabled = data != null && data.enabled();

        if (!shouldAutoPickRun(
                PaveletConfig.getInstance().enableBlueprintAutoPick,
                PaveletServerState.isVisualBlueprintOnly(client.player),
                PaveletServerState.isStencilLocked(),
                session.size(),
                enabled,
                client.player.isShiftKeyDown()
        )) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastSlotSwitchTime < currentCooldownMs) {
            return;
        }
        if (client.mouseHandler != null && !client.mouseHandler.isMouseGrabbed()) {
            return; // Player is inside a screen, GUI, chat, or pause menu
        }

        ItemStack held = client.player.getMainHandItem();
        if (isCombatOrFoodItem(held)) {
            return; // Protect combat, food, and consumable items from being hijacked
        }

        PathPreset preset = PathPresetManager.getClientPreset(data.activePreset());
        boolean holdingBoundTool = ClientInteractionHandler.isPaveletActive(held, data);
        boolean holdingBlueprintMaterial = isEligibleBlueprintMaterial(held, preset);

        if (!holdingBoundTool && !holdingBlueprintMaterial) {
            return;
        }

        if (client.hitResult instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
            int radius = data.radiusOverride() > 0 ? data.radiusOverride() : PaveletConfig.getInstance().defaultRadius;
            Map<BlockPos, BlockState> plannedStates = session.getOrComputePlannedStates(client.level, preset, radius);

            BlockPos targetPos = resolvePlannedTargetPos(client.level, plannedStates, blockHit);
            if (targetPos == null || !ClientInteractionHandler.isWithinReach(client.player, targetPos)) {
                return;
            }

            BlockState targetState = plannedStates.get(targetPos);
            if (targetState != null) {
                BlockState currentState = client.level.getBlockState(targetPos);
                if (!BlueprintProgressTracker.isBlockMatchingTarget(currentState, targetState)) {
                    int slot = resolveHotbarSlotForTarget(client.player.getInventory(), currentState, targetState);
                    if (slot >= 0 && client.player.getInventory().getSelectedSlot() != slot) {
                        client.player.getInventory().setSelectedSlot(slot);
                        if (client.getConnection() != null) {
                            client.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
                        }
                        lastSlotSwitchTime = now;
                        currentCooldownMs = (BASE_COOLDOWN_MS - JITTER_MS) + RANDOM.nextLong(2 * JITTER_MS + 1);
                    }
                }
            }
        }
    }

    /**
     * Resolves which unbuilt planned block position a player's crosshair is targeting.
     * Handles both aiming directly at an unbuilt ground block and aiming at the floor or side wall
     * of a dug-out AIR/replaceable hole whose placement slot ({@code hitPos.relative(hitDirection)})
     * belongs to the planned blueprint.
     */
    public static BlockPos resolvePlannedTargetPos(
            Map<BlockPos, BlockState> plannedStates,
            BlockPos hitPos,
            Direction hitDirection,
            Function<BlockPos, BlockState> worldStateLookup
    ) {
        if (plannedStates == null || plannedStates.isEmpty() || hitPos == null || worldStateLookup == null) {
            return null;
        }

        boolean hitUnbuilt = isUnbuiltPlannedPos(plannedStates, hitPos, worldStateLookup);
        if (hitUnbuilt) {
            BlockState hitWorldState = worldStateLookup.apply(hitPos);
            // Vanilla replaces replaceable hitPos directly (e.g. short_grass, 1-layer snow) instead of adjacent face
            if (hitWorldState != null && hitWorldState.canBeReplaced()) {
                return hitPos;
            }
        }

        BlockPos placePos = hitDirection != null ? hitPos.relative(hitDirection) : null;
        if (isUnbuiltPlannedPos(plannedStates, placePos, worldStateLookup)) {
            BlockState placeWorldState = worldStateLookup.apply(placePos);
            if (placeWorldState == null || placeWorldState.isAir() || placeWorldState.canBeReplaced()) {
                return placePos;
            }
        }

        return hitUnbuilt ? hitPos : null;
    }

    /**
     * Convenience overload resolving the targeted planned block directly from a live client level and hit result.
     */
    public static BlockPos resolvePlannedTargetPos(
            Level level,
            Map<BlockPos, BlockState> plannedStates,
            BlockHitResult blockHit
    ) {
        if (level == null || blockHit == null || blockHit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        return resolvePlannedTargetPos(plannedStates, blockHit.getBlockPos(), blockHit.getDirection(), level::getBlockState);
    }

    private static boolean isUnbuiltPlannedPos(
            Map<BlockPos, BlockState> plannedStates,
            BlockPos pos,
            Function<BlockPos, BlockState> worldStateLookup
    ) {
        if (pos == null) {
            return false;
        }
        BlockState targetState = plannedStates.get(pos);
        if (targetState == null) {
            return false;
        }
        BlockState currentState = worldStateLookup.apply(pos);
        return currentState == null || !BlueprintProgressTracker.isBlockMatchingTarget(currentState, targetState);
    }

    /**
     * Resolves the best hotbar slot (0..8) to build targetState over currentState in Blueprint Mode.
     * Handles Blocks.DIRT_PATH smartly: picks a shovel when ground is convertible soil,
     * checks direct Dirt Path item (Creative) next, and falls back to Items.DIRT for Survival.
     */
    public static int resolveHotbarSlotForTarget(Container inventory, BlockState currentState, BlockState targetState) {
        if (inventory == null || targetState == null || targetState.isAir()) {
            return -1;
        }
        if (targetState.is(Blocks.DIRT_PATH)) {
            if (currentState != null && InventoryValidator.isConvertibleToDirtPath(currentState)) {
                return findShovelHotbarSlot(inventory);
            }
            int directDirtPath = findMatchingHotbarSlot(inventory, Items.DIRT_PATH);
            if (directDirtPath >= 0) {
                return directDirtPath;
            }
            return findMatchingHotbarSlot(inventory, Items.DIRT);
        }
        Item neededItem = targetState.getBlock().asItem();
        if (neededItem == null || neededItem == Items.AIR) {
            return -1;
        }
        return findMatchingHotbarSlot(inventory, neededItem);
    }

    public static int findShovelHotbarSlot(Container inventory) {
        if (inventory == null) {
            return -1;
        }
        int maxSlots = Math.min(9, inventory.getContainerSize());
        for (int slot = 0; slot < maxSlots; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && ToolRequirementResolver.isMatchingTool(stack, ItemTags.SHOVELS)) {
                return slot;
            }
        }
        return -1;
    }

    public static int findMatchingHotbarSlot(Container inventory, Item neededItem) {
        if (inventory == null || neededItem == null || neededItem == Items.AIR) {
            return -1;
        }
        int maxSlots = Math.min(9, inventory.getContainerSize());
        for (int slot = 0; slot < maxSlots; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(neededItem)) {
                return slot;
            }
        }
        return -1;
    }

    public static boolean isCombatOrFoodItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.has(DataComponents.FOOD)) {
            return true;
        }
        if (stack.is(ItemTags.SWORDS)
                || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.PICKAXES)
                || stack.is(ItemTags.BOW_ENCHANTABLE)
                || stack.is(ItemTags.CROSSBOW_ENCHANTABLE)) {
            return true;
        }
        Item item = stack.getItem();
        if (item instanceof ShieldItem
                || item instanceof TridentItem
                || item instanceof MaceItem
                || item instanceof ProjectileWeaponItem) {
            return true;
        }
        return item == Items.WOODEN_SWORD || item == Items.STONE_SWORD
                || item == Items.IRON_SWORD || item == Items.GOLDEN_SWORD
                || item == Items.DIAMOND_SWORD || item == Items.NETHERITE_SWORD
                || item == Items.WOODEN_AXE || item == Items.STONE_AXE
                || item == Items.IRON_AXE || item == Items.GOLDEN_AXE
                || item == Items.DIAMOND_AXE || item == Items.NETHERITE_AXE
                || item == Items.WOODEN_PICKAXE || item == Items.STONE_PICKAXE
                || item == Items.IRON_PICKAXE || item == Items.GOLDEN_PICKAXE
                || item == Items.DIAMOND_PICKAXE || item == Items.NETHERITE_PICKAXE
                || item == Items.BOW || item == Items.CROSSBOW;
    }

    /**
     * Checks whether the held item belongs to the active blueprint preset's palette
     * (including dirt/shovels when the preset uses dirt_path).
     * Never matches empty hands or unrelated non-palette blocks (e.g. torches, chests, planks).
     */
    public static boolean isEligibleBlueprintMaterial(ItemStack stack, PathPreset preset) {
        if (stack == null || stack.isEmpty() || preset == null || preset.palette() == null) {
            return false;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        boolean presetUsesDirtPath = false;
        for (var entry : preset.palette()) {
            if (entry != null && entry.blockId() != null) {
                if (entry.blockId().equals(itemId)) {
                    return true;
                }
                if (entry.blockId().equals(BuiltInRegistries.BLOCK.getKey(Blocks.DIRT_PATH))) {
                    presetUsesDirtPath = true;
                }
            }
        }
        if (presetUsesDirtPath) {
            return stack.is(Items.DIRT) || ToolRequirementResolver.isMatchingTool(stack, ItemTags.SHOVELS);
        }
        return false;
    }
}
