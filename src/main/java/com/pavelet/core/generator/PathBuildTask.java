package com.pavelet.core.generator;

import com.pavelet.api.event.PaveletBlockEditCallback;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.scanner.FoliageClearer;
import com.pavelet.core.scanner.GroundScanner;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.economy.ContainerDepositHelper;
import com.pavelet.economy.DurabilityManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.server.history.BlockChangeSnapshot;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.history.PathChangeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Encapsulates an active multi-block path mutation task executed across server ticks.
 * Supports dynamic omni-directional proximity building in survival mode with TOCTOU safety checks.
 */
public class PathBuildTask {

    public enum BuildMode {
        INSTANT,    // Creative or non-proximity survival: full batch budget, no range limit
        PROXIMITY   // Survival: rate-limited, omni-directional range-gated
    }

    private final UUID playerId;
    private final List<BlockPos> plannedGroundPositions;
    private final Map<BlockPos, BlockState> targetBlockStates;
    private final Map<BlockPos, List<BlockPos>> foliageToClear;
    private final boolean isCreative;
    private final BuildMode buildMode;
    private final ResourceKey<Level> dimension;
    private final PathPreset preset;
    private final Identifier boundToolId;
    private final boolean allowPaletteBlockMatch;
    private final boolean personalPreset;
    private final LinkedHashSet<BlockPos> remainingPositions;
    private final List<BlockChangeSnapshot> recordedChanges = new ArrayList<>();
    private final Map<BlockPos, Item> deductedItemsByPos = new HashMap<>();

    private boolean progressiveMaterialDeduction = false;
    private boolean hasTrackedDeductions = false;
    private boolean refunded = false;
    private boolean historyRecorded = false;
    private boolean protectedSkipNotified = false;
    private boolean unloadedSkipNotified = false;
    private int skippedCount = 0;
    private int cooldownTicks = 0;
    private volatile boolean cancelled = false;
    private volatile Item pausedMissingItem = null;

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative,
            BuildMode buildMode,
            ResourceKey<Level> dimension,
            PathPreset preset,
            Identifier boundToolId
    ) {
        this(playerId, plannedGroundPositions, targetBlockStates, foliageToClear, isCreative, buildMode, dimension, preset, boundToolId, true);
    }

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative,
            BuildMode buildMode,
            ResourceKey<Level> dimension,
            PathPreset preset,
            Identifier boundToolId,
            boolean allowPaletteBlockMatch
    ) {
        this(playerId, plannedGroundPositions, targetBlockStates, foliageToClear, isCreative, buildMode, dimension, preset, boundToolId, allowPaletteBlockMatch, !allowPaletteBlockMatch);
    }

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative,
            BuildMode buildMode,
            ResourceKey<Level> dimension,
            PathPreset preset,
            Identifier boundToolId,
            boolean allowPaletteBlockMatch,
            boolean personalPreset
    ) {
        this.playerId = Objects.requireNonNull(playerId, "playerId must not be null");
        this.plannedGroundPositions = plannedGroundPositions != null ? List.copyOf(plannedGroundPositions) : List.of();
        this.targetBlockStates = targetBlockStates != null ? Map.copyOf(targetBlockStates) : Map.of();
        this.foliageToClear = foliageToClear != null ? Map.copyOf(foliageToClear) : Map.of();
        this.isCreative = isCreative;
        this.buildMode = buildMode != null ? buildMode : (isCreative ? BuildMode.INSTANT : BuildMode.PROXIMITY);
        this.dimension = dimension;
        this.preset = preset;
        this.boundToolId = boundToolId != null ? boundToolId : PlayerPaveletData.getDefaultBoundTool();
        this.allowPaletteBlockMatch = allowPaletteBlockMatch;
        this.personalPreset = personalPreset;
        this.remainingPositions = new LinkedHashSet<>(this.plannedGroundPositions);
    }

    public boolean isPersonalPreset() {
        return personalPreset;
    }

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative,
            BuildMode buildMode,
            ResourceKey<Level> dimension
    ) {
        this(playerId, plannedGroundPositions, targetBlockStates, foliageToClear, isCreative, buildMode, dimension, null, null);
    }

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative,
            BuildMode buildMode
    ) {
        this(playerId, plannedGroundPositions, targetBlockStates, foliageToClear, isCreative, buildMode, null, null, null);
    }

    public PathBuildTask(
            UUID playerId,
            List<BlockPos> plannedGroundPositions,
            Map<BlockPos, BlockState> targetBlockStates,
            Map<BlockPos, List<BlockPos>> foliageToClear,
            boolean isCreative
    ) {
        this(playerId, plannedGroundPositions, targetBlockStates, foliageToClear, isCreative,
                isCreative ? BuildMode.INSTANT : BuildMode.PROXIMITY, null, null, null);
    }

    public synchronized int executeBatch(LevelAccessor world, Container container, ItemStack toolStack, int budget) {
        return executeBatch(world, container, toolStack, budget, null);
    }

    public synchronized int executeBatch(LevelAccessor world, Container container, ItemStack toolStack, int budget, ServerPlayer player) {
        if (world == null || cancelled || isComplete() || budget <= 0) {
            return 0;
        }

        ResourceKey<Level> worldDim = resolveWorldDimension(world);
        if (dimension != null && worldDim != null && !dimension.equals(worldDim)) {
            return 0;
        }

        if (buildMode == BuildMode.PROXIMITY) {
            if (cooldownTicks > 0) {
                cooldownTicks--;
                return 0;
            }
            budget = 1;
        }

        this.pausedMissingItem = null;

        PaveletConfig config = PaveletConfig.getInstance();
        boolean shouldConsumeDurability = config.consumeToolDurability;
        boolean requireToolType = config.requireCorrectToolType;
        boolean requireMaterials = config.requireMaterialsInSurvival;
        boolean useProgressiveMaterials = !isCreative && requireMaterials && progressiveMaterialDeduction;
        double reachDistance = config.survivalReachDistance;
        int tickCooldown = Math.max(1, 20 / Math.max(1, config.survivalBlocksPerSecond));

        int executedCount = 0;
        int attemptedCount = 0;
        Map<Item, Integer> skippedRefunds = null;
        boolean hadProtectedSkip = false;
        boolean hadUnloadedSkip = false;
        ServerLevel serverLevel = (world instanceof ServerLevel sl) ? sl : null;
        ServerPlayer serverPlayer = player != null ? player :
                (serverLevel != null && serverLevel.getServer() != null)
                        ? serverLevel.getServer().getPlayerList().getPlayer(playerId) : null;

        while (!remainingPositions.isEmpty() && attemptedCount < budget && !cancelled) {
            BlockPos groundPos;

            if (buildMode == BuildMode.PROXIMITY && serverPlayer != null) {
                groundPos = findClosestBuildableBlock(
                        serverPlayer.position(), reachDistance, world, serverLevel, container, useProgressiveMaterials);
                if (groundPos == null) {
                    break;
                }
            } else if (useProgressiveMaterials) {
                groundPos = findNextBuildableBlock(world, serverLevel, container);
                if (groundPos == null) {
                    break;
                }
            } else {
                groundPos = remainingPositions.iterator().next();
            }

            if (serverLevel != null && !serverLevel.hasChunkAt(groundPos)) {
                if (buildMode == BuildMode.PROXIMITY) {
                    break;
                }
                // In INSTANT mode, skip & refund unloaded positions so the queue never stalls forever
                skippedRefunds = accumulateRefund(skippedRefunds, resolveRefundItemForPosition(groundPos, world, targetBlockStates.get(groundPos)));
                remainingPositions.remove(groundPos);
                deductedItemsByPos.remove(groundPos);
                skippedCount++;
                attemptedCount++;
                hadUnloadedSkip = true;
                continue;
            }

            BlockState targetState = targetBlockStates.get(groundPos);
            List<BlockPos> foliage = foliageToClear.get(groundPos);

            if (targetState != null && !targetState.isAir()) {
                BlockState currentState = world.getBlockState(groundPos);
                boolean needsGroundMutation = DurabilityManager.shouldMutate(currentState, targetState);

                // Re-validate TOCTOU world safety & Survival placeability before mutating
                if (needsGroundMutation) {
                    boolean unsafeGround = !isCurrentGroundSafeToMutate(currentState)
                            || (!isCreative && !InventoryValidator.isSurvivalPlaceableTarget(targetState));
                    if (unsafeGround || isPositionBlocked(world, serverLevel, serverPlayer, groundPos, targetState)) {
                        skippedRefunds = accumulateRefund(skippedRefunds, resolveRefundItemForPosition(groundPos, world, targetState));
                        remainingPositions.remove(groundPos);
                        deductedItemsByPos.remove(groundPos);
                        skippedCount++;
                        attemptedCount++;
                        hadProtectedSkip = true;
                        continue;
                    }
                } else {
                    // Ground already matches targetState (idempotent): refund any tracked upfront item for this pos
                    Item alreadyDeducted = deductedItemsByPos.remove(groundPos);
                    if (alreadyDeducted != null && alreadyDeducted != Items.AIR) {
                        skippedRefunds = accumulateRefund(skippedRefunds, alreadyDeducted);
                    }
                }

                ItemStack activeTool = toolStack;
                boolean woreTool = false;

                if (needsGroundMutation) {
                    Item progressiveNeededItem = null;
                    if (useProgressiveMaterials) {
                        Item candidate = InventoryValidator.getRequiredItem(currentState, targetState);
                        if (candidate != null && candidate != Items.AIR) {
                            if (container == null || InventoryValidator.countItem(container, candidate) < 1) {
                                this.pausedMissingItem = candidate;
                                break;
                            }
                            progressiveNeededItem = candidate;
                        }
                    }

                    boolean shouldWearTool = false;
                    if (!isCreative && requireToolType) {
                        var requiredTag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
                        if (requiredTag != null) {
                            if (serverPlayer != null) {
                                activeTool = PathTaskToolHelper.ensureMatchingTool(serverPlayer, activeTool, currentState, targetState);
                                if (activeTool == null) {
                                    cancel(serverPlayer, world);
                                    break;
                                }
                            }
                            shouldWearTool = shouldConsumeDurability && activeTool != null && !activeTool.isEmpty();
                        }
                    } else if (!isCreative && shouldConsumeDurability) {
                        if (serverPlayer != null) {
                            activeTool = PathTaskToolHelper.ensureMatchingBoundTool(serverPlayer, activeTool, boundToolId);
                            if (activeTool == null) {
                                cancel(serverPlayer, world);
                                break;
                            }
                            shouldWearTool = !activeTool.isEmpty();
                        } else if (activeTool != null && !activeTool.isEmpty()) {
                            shouldWearTool = true;
                        }
                    }

                    // Deduct exact 1 item right before applying tool wear and placing the block
                    if (progressiveNeededItem != null) {
                        if (!InventoryValidator.deductMaterial(container, progressiveNeededItem, 1)) {
                            this.pausedMissingItem = progressiveNeededItem;
                            break;
                        }
                    }

                    if (shouldWearTool) {
                        PathTaskToolHelper.applyToolWear(serverPlayer, activeTool);
                        woreTool = true;
                    }

                    // Clear foliage BEFORE replacing ground so non-soil targets (e.g. dirt_path/cobblestone)
                    // do not pop off surface plants via vanilla neighbor updates before Creative snapshotting runs
                    if (foliage != null && !foliage.isEmpty()) {
                        clearValidFoliageSafely(world, serverLevel, serverPlayer, foliage);
                    }

                    if (isCreative) {
                        recordedChanges.add(new BlockChangeSnapshot(groundPos, currentState, targetState));
                    }
                    world.setBlock(groundPos, targetState, Block.UPDATE_ALL);
                } else if (foliage != null && !foliage.isEmpty()) {
                    // Ground already matches target; still clear still-valid corridor foliage safely
                    clearValidFoliageSafely(world, serverLevel, serverPlayer, foliage);
                }

                remainingPositions.remove(groundPos);
                deductedItemsByPos.remove(groundPos);
                attemptedCount++;
                executedCount++;
                toolStack = serverPlayer != null ? serverPlayer.getMainHandItem() : activeTool;

                if (woreTool && activeTool != null && activeTool.isEmpty() && serverPlayer != null) {
                    boolean canContinue = PathTaskToolHelper.handlePostPlacementBreakage(
                            serverPlayer, activeTool, currentState, targetState,
                            requireToolType, boundToolId, !remainingPositions.isEmpty()
                    );
                    toolStack = serverPlayer.getMainHandItem();
                    if (!canContinue) {
                        cancel(serverPlayer, world);
                        break;
                    }
                }

                if (buildMode == BuildMode.PROXIMITY) {
                    cooldownTicks = tickCooldown;
                }
            } else {
                remainingPositions.remove(groundPos);
                deductedItemsByPos.remove(groundPos);
                attemptedCount++;
                executedCount++;
            }
        }

        if (skippedRefunds != null && !skippedRefunds.isEmpty()) {
            if (serverPlayer != null) {
                ContainerDepositHelper.refundToPlayer(serverPlayer, skippedRefunds);
            } else if (container != null) {
                ContainerDepositHelper.refundToContainer(container, skippedRefunds);
            }
        }

        if (hadProtectedSkip && serverPlayer != null && !protectedSkipNotified) {
            protectedSkipNotified = true;
            String msg = progressiveMaterialDeduction
                    ? "§7[§6Pavelet§7] §eSome protected or modified positions were skipped."
                    : "§7[§6Pavelet§7] §eSome protected or modified positions were skipped and their materials were refunded.";
            serverPlayer.sendSystemMessage(Component.literal(msg), false);
        }
        if (hadUnloadedSkip && serverPlayer != null && !unloadedSkipNotified) {
            unloadedSkipNotified = true;
            String msg = progressiveMaterialDeduction
                    ? "§7[§6Pavelet§7] §eSome positions in unloaded chunks were skipped."
                    : "§7[§6Pavelet§7] §eSome positions in unloaded chunks were skipped and their materials were refunded.";
            serverPlayer.sendSystemMessage(Component.literal(msg), false);
        }

        if (isComplete()) {
            commitCreativeHistoryIfNeeded(world);
        }

        return executedCount;
    }

    private Map<Item, Integer> accumulateRefund(Map<Item, Integer> map, Item item) {
        if (item == null || item == Items.AIR) {
            return map;
        }
        if (map == null) {
            map = new LinkedHashMap<>();
        }
        map.merge(item, 1, Integer::sum);
        return map;
    }

    /**
     * TOCTOU safety guard ensuring a ground block has not been replaced with an ore,
     * player structure, fluid, or non-matching block since path planning.
     */
    protected boolean isCurrentGroundSafeToMutate(BlockState currentState) {
        if (currentState == null || currentState.isAir()) {
            return false;
        }
        if (!currentState.getFluidState().isEmpty()) {
            return false;
        }
        if (GroundScanner.isOre(currentState) || GroundScanner.isProtectedStructure(currentState)) {
            return false;
        }
        if (preset != null) {
            return GroundScanner.isMatchPreset(currentState, preset, allowPaletteBlockMatch);
        }
        return true;
    }

    /**
     * Re-validates foliage positions against TOCTOU modifications, checks 3D claim/spawn protection
     * atomically for DoublePlantBlock halves, snapshots Creative states BEFORE destruction,
     * and destroys top-down (descending Y) to avoid cascading double-plant breakage.
     */
    private void clearValidFoliageSafely(
            LevelAccessor world,
            ServerLevel serverLevel,
            ServerPlayer serverPlayer,
            List<BlockPos> plannedFoliage
    ) {
        // 1. Filter to positions that are STILL replaceable foliage and loaded
        LinkedHashMap<BlockPos, BlockState> validFoliage = new LinkedHashMap<>();
        for (BlockPos pos : plannedFoliage) {
            if (pos == null) continue;
            if (serverLevel != null && !serverLevel.hasChunkAt(pos)) continue;
            BlockState state = world.getBlockState(pos);
            if (!FoliageClearer.isReplaceableFoliage(state)) {
                continue; // TOCTOU guard: block was changed to something non-foliage (e.g. chest)
            }
            validFoliage.put(pos.immutable(), state);
        }

        if (validFoliage.isEmpty()) {
            return;
        }

        // 2. Identify allowed positions (for DoublePlantBlock, BOTH halves must be permitted)
        Set<BlockPos> blockedDoublePlantHalves = new HashSet<>();
        List<BlockPos> allowedPositions = new ArrayList<>();
        LinkedHashMap<BlockPos, BlockState> extraPartners = new LinkedHashMap<>();

        for (Map.Entry<BlockPos, BlockState> entry : validFoliage.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();

            if (blockedDoublePlantHalves.contains(pos)) {
                continue;
            }

            if (isFoliageEditBlocked(serverLevel, serverPlayer, pos)) {
                markDoublePlantPartnerBlocked(pos, state, blockedDoublePlantHalves);
                continue;
            }

            // If this is a DoublePlantBlock, also verify its partner half is loaded & unprotected
            BlockPos partner = getDoublePlantPartner(pos, state);
            if (partner != null) {
                BlockState partnerState = world.getBlockState(partner);
                if (partnerState.getBlock() instanceof DoublePlantBlock) {
                    if ((serverLevel != null && !serverLevel.hasChunkAt(partner))
                            || isFoliageEditBlocked(serverLevel, serverPlayer, partner)) {
                        blockedDoublePlantHalves.add(pos);
                        blockedDoublePlantHalves.add(partner);
                        continue;
                    }
                    // Defer adding partner until after iteration to avoid ConcurrentModificationException
                    if (!validFoliage.containsKey(partner)) {
                        extraPartners.putIfAbsent(partner.immutable(), partnerState);
                    }
                }
            }

            allowedPositions.add(pos);
        }

        if (!extraPartners.isEmpty()) {
            validFoliage.putAll(extraPartners);
            for (BlockPos partnerPos : extraPartners.keySet()) {
                if (!blockedDoublePlantHalves.contains(partnerPos) && !allowedPositions.contains(partnerPos)) {
                    allowedPositions.add(partnerPos);
                }
            }
        }

        if (allowedPositions.isEmpty()) {
            return;
        }

        // 3. Snapshot all states BEFORE destroying anything (prevents upper half of DoublePlantBlock reading as AIR)
        if (isCreative) {
            for (BlockPos pos : allowedPositions) {
                BlockState beforeState = validFoliage.get(pos);
                if (beforeState != null && !beforeState.isAir()) {
                    recordedChanges.add(new BlockChangeSnapshot(pos, beforeState, Blocks.AIR.defaultBlockState()));
                }
            }
        }

        // 4. Destroy in descending Y order (top-down) so upper halves are removed cleanly before lower halves
        allowedPositions.sort(Comparator.comparingInt((BlockPos p) -> p.getY()).reversed());
        for (BlockPos pos : allowedPositions) {
            world.destroyBlock(pos, false, serverPlayer, 512);
        }
    }

    private boolean isFoliageEditBlocked(ServerLevel serverLevel, ServerPlayer serverPlayer, BlockPos pos) {
        if (serverLevel == null) {
            return false;
        }
        if (serverPlayer != null && serverLevel.getServer() != null
                && serverLevel.getServer().isUnderSpawnProtection(serverLevel, pos, serverPlayer)) {
            return true;
        }
        return PaveletBlockEditCallback.EVENT.invoker()
                .onBlockEdit(serverLevel, serverPlayer, pos, Blocks.AIR.defaultBlockState()) == InteractionResult.FAIL;
    }

    private static BlockPos getDoublePlantPartner(BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof DoublePlantBlock && state.hasProperty(DoublePlantBlock.HALF)) {
            DoubleBlockHalf half = state.getValue(DoublePlantBlock.HALF);
            return half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        return null;
    }

    private static void markDoublePlantPartnerBlocked(BlockPos pos, BlockState state, Set<BlockPos> blockedSet) {
        blockedSet.add(pos);
        BlockPos partner = getDoublePlantPartner(pos, state);
        if (partner != null) {
            blockedSet.add(partner);
        }
    }

    public synchronized Map<BlockPos, Item> computeRequiredMaterialsByPosition(LevelAccessor world) {
        if (isCreative) return Map.of();
        ServerLevel sl = (world instanceof ServerLevel s) ? s : null;
        Map<BlockPos, Item> reqsByPos = new LinkedHashMap<>();
        for (BlockPos pos : plannedGroundPositions) {
            BlockState target = targetBlockStates.get(pos);
            if (target != null && !target.isAir()) {
                BlockState current = (world != null && (sl == null || sl.hasChunkAt(pos))) ? world.getBlockState(pos) : null;
                Item item = InventoryValidator.getRequiredItem(current, target);
                if (item != null && item != Items.AIR) {
                    reqsByPos.put(pos, item);
                }
            }
        }
        return Collections.unmodifiableMap(reqsByPos);
    }

    public synchronized void enableProgressiveMaterialDeduction() {
        this.progressiveMaterialDeduction = true;
        this.deductedItemsByPos.clear();
        this.hasTrackedDeductions = false;
    }

    public synchronized boolean isProgressiveMaterialDeduction() {
        return progressiveMaterialDeduction;
    }

    public synchronized boolean hasUpfrontDeductions() {
        return !progressiveMaterialDeduction && hasTrackedDeductions && !deductedItemsByPos.isEmpty();
    }

    public Item getPausedMissingItem() {
        return pausedMissingItem;
    }

    public synchronized void recordUpfrontDeductions(Map<BlockPos, Item> deductedByPos) {
        this.progressiveMaterialDeduction = false;
        this.deductedItemsByPos.clear();
        if (deductedByPos != null && !deductedByPos.isEmpty()) {
            this.deductedItemsByPos.putAll(deductedByPos);
        }
        this.hasTrackedDeductions = true;
    }

    public Map<Item, Integer> getRequiredMaterials(LevelAccessor world) {
        if (isCreative) return Map.of();
        Map<Item, Integer> reqs = new LinkedHashMap<>();
        for (Item item : computeRequiredMaterialsByPosition(world).values()) {
            reqs.merge(item, 1, Integer::sum);
        }
        return Collections.unmodifiableMap(reqs);
    }

    public synchronized Map<Item, Integer> computeRemainingRefundMaterials(LevelAccessor world) {
        if (isCreative || progressiveMaterialDeduction || remainingPositions.isEmpty()) return Map.of();
        Map<Item, Integer> toRefund = new LinkedHashMap<>();
        for (BlockPos pos : remainingPositions) {
            BlockState target = targetBlockStates.get(pos);
            Item item = resolveRefundItemForPosition(pos, world, target);
            if (item != null && item != Items.AIR) {
                toRefund.merge(item, 1, Integer::sum);
            }
        }
        return Collections.unmodifiableMap(toRefund);
    }

    public synchronized void refundRemainingMaterials(ServerPlayer player, LevelAccessor world) {
        if (isCreative || progressiveMaterialDeduction || player == null || refunded || remainingPositions.isEmpty()) return;
        refunded = true;
        Map<Item, Integer> toRefund = computeRemainingRefundMaterials(world);
        if (!toRefund.isEmpty()) {
            ContainerDepositHelper.refundToPlayer(player, toRefund);
        }
        deductedItemsByPos.clear();
    }

    private Item resolveRefundItemForPosition(BlockPos pos, LevelAccessor world, BlockState targetState) {
        if (isCreative || progressiveMaterialDeduction) {
            return Items.AIR;
        }
        if (hasTrackedDeductions) {
            return deductedItemsByPos.getOrDefault(pos, Items.AIR);
        }
        if (!PaveletConfig.getInstance().requireMaterialsInSurvival) {
            return Items.AIR;
        }
        if (targetState == null || targetState.isAir()) {
            return Items.AIR;
        }
        ServerLevel sl = (world instanceof ServerLevel s) ? s : null;
        BlockState current = (world != null && (sl == null || sl.hasChunkAt(pos))) ? world.getBlockState(pos) : null;
        Item item = InventoryValidator.getRequiredItem(current, targetState);
        return item != null ? item : Items.AIR;
    }

    protected boolean isPositionBlocked(
            LevelAccessor world,
            ServerLevel serverLevel,
            ServerPlayer serverPlayer,
            BlockPos pos,
            BlockState targetState
    ) {
        if (serverLevel == null) {
            return false;
        }
        if (serverPlayer != null && serverLevel.getServer() != null
                && serverLevel.getServer().isUnderSpawnProtection(serverLevel, pos, serverPlayer)) {
            return true;
        }
        return PaveletBlockEditCallback.EVENT.invoker()
                .onBlockEdit(serverLevel, serverPlayer, pos, targetState) == InteractionResult.FAIL;
    }

    protected ResourceKey<Level> resolveWorldDimension(LevelAccessor world) {
        return (world instanceof Level level) ? level.dimension() : null;
    }

    private void commitCreativeHistoryIfNeeded(LevelAccessor world) {
        if (!isCreative || historyRecorded || recordedChanges.isEmpty()) {
            return;
        }
        historyRecorded = true;
        ResourceKey<Level> targetDim = this.dimension;
        if (targetDim == null) {
            ResourceKey<Level> resolved = resolveWorldDimension(world);
            targetDim = resolved != null ? resolved : Level.OVERWORLD;
        }
        PathChangeSet changeSet = new PathChangeSet(playerId, targetDim, recordedChanges, System.currentTimeMillis());
        CreativePathHistoryManager.getInstance().recordChangeSet(playerId, changeSet);
    }

    private BlockPos findClosestBuildableBlock(
            Vec3 playerPos,
            double reachDistance,
            LevelAccessor world,
            ServerLevel serverLevel,
            Container container,
            boolean checkProgressiveMaterials
    ) {
        BlockPos closestBuildable = null;
        double minBuildableDistSq = Double.MAX_VALUE;
        BlockPos closestFallback = null;
        double minFallbackDistSq = Double.MAX_VALUE;
        double reachSq = reachDistance * reachDistance;
        Map<Item, Boolean> itemAvailability = checkProgressiveMaterials ? new HashMap<>() : null;

        for (BlockPos pos : remainingPositions) {
            double distSq = Vec3.atCenterOf(pos).distanceToSqr(playerPos);
            if (distSq > reachSq) {
                continue;
            }
            if (closestFallback == null || distSq < minFallbackDistSq) {
                minFallbackDistSq = distSq;
                closestFallback = pos;
            }
            if (!checkProgressiveMaterials) {
                continue;
            }
            if (canExecuteWithoutMaterialBlock(pos, world, serverLevel, container, itemAvailability)) {
                if (closestBuildable == null || distSq < minBuildableDistSq) {
                    minBuildableDistSq = distSq;
                    closestBuildable = pos;
                }
            }
        }
        return closestBuildable != null ? closestBuildable : closestFallback;
    }

    private BlockPos findNextBuildableBlock(
            LevelAccessor world,
            ServerLevel serverLevel,
            Container container
    ) {
        if (remainingPositions.isEmpty()) {
            return null;
        }
        Map<Item, Boolean> itemAvailability = new HashMap<>();
        BlockPos first = null;
        for (BlockPos pos : remainingPositions) {
            if (first == null) {
                first = pos;
            }
            if (canExecuteWithoutMaterialBlock(pos, world, serverLevel, container, itemAvailability)) {
                return pos;
            }
        }
        return first;
    }

    private boolean canExecuteWithoutMaterialBlock(
            BlockPos pos,
            LevelAccessor world,
            ServerLevel serverLevel,
            Container container,
            Map<Item, Boolean> itemAvailability
    ) {
        if (serverLevel != null && !serverLevel.hasChunkAt(pos)) {
            return true;
        }
        BlockState targetState = targetBlockStates.get(pos);
        if (targetState == null || targetState.isAir()) {
            return true;
        }
        BlockState currentState = world.getBlockState(pos);
        if (!DurabilityManager.shouldMutate(currentState, targetState)) {
            return true;
        }
        if (!isCurrentGroundSafeToMutate(currentState)
                || (!isCreative && !InventoryValidator.isSurvivalPlaceableTarget(targetState))) {
            return true;
        }
        Item needed = InventoryValidator.getRequiredItem(currentState, targetState);
        if (needed == null || needed == Items.AIR) {
            return true;
        }
        if (container == null) {
            return false;
        }
        return itemAvailability.computeIfAbsent(needed, item -> InventoryValidator.countItem(container, item) >= 1);
    }

    public synchronized int executeBatch(ServerLevel world, ServerPlayer player, int budget) {
        Container container = (player != null && !isCreative) ? player.getInventory() : null;
        ItemStack toolStack = (player != null && !isCreative) ? player.getMainHandItem() : ItemStack.EMPTY;
        return executeBatch(world, container, toolStack, budget, player);
    }

    public synchronized void cancel() {
        this.cancelled = true;
        this.pausedMissingItem = null;
        commitCreativeHistoryIfNeeded(null);
    }

    public synchronized void cancel(ServerPlayer player, LevelAccessor world) {
        this.cancelled = true;
        this.pausedMissingItem = null;
        commitCreativeHistoryIfNeeded(world);
        refundRemainingMaterials(player, world);
    }

    public synchronized boolean isComplete() { return cancelled || remainingPositions.isEmpty(); }
    public UUID getPlayerId() { return playerId; }
    public BuildMode getBuildMode() { return buildMode; }
    public ResourceKey<Level> getDimension() { return dimension; }
    public Identifier getBoundToolId() { return boundToolId; }
    public synchronized int getSkippedCount() { return skippedCount; }
    public synchronized int getCurrentProgressIndex() { return Math.max(0, plannedGroundPositions.size() - remainingPositions.size() - skippedCount); }
    public synchronized int getEffectiveTotalBlocks() { return Math.max(0, plannedGroundPositions.size() - skippedCount); }
    public synchronized Set<BlockPos> getRemainingPositions() { return Collections.unmodifiableSet(remainingPositions); }
    public int getTotalBlocks() { return plannedGroundPositions.size(); }
    public boolean isCancelled() { return cancelled; }
    public boolean isCreative() { return isCreative; }
    public List<BlockPos> getPlannedGroundPositions() { return plannedGroundPositions; }
}
