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
import com.pavelet.util.PaveletMessages;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Encapsulates an active multi-block path mutation task executed across server ticks.
 * Supports omni-directional proximity building in Survival mode and re-checks world
 * safety before each block change.
 */
public class PathBuildTask {

    public enum BuildMode {
        INSTANT,
        PROXIMITY
    }

    public static final class Builder {
        private final UUID playerId;
        private List<BlockPos> plannedGroundPositions = List.of();
        private Map<BlockPos, BlockState> targetBlockStates = Map.of();
        private Map<BlockPos, List<BlockPos>> foliageToClear = Map.of();
        private boolean isCreative = false;
        private BuildMode buildMode = null;
        private ResourceKey<Level> dimension = null;
        private PathPreset preset = null;
        private Identifier boundToolId = null;
        private boolean allowPaletteBlockMatch = true;
        private Boolean personalPreset = null;

        private Builder(UUID playerId) {
            this.playerId = Objects.requireNonNull(playerId, "playerId must not be null");
        }

        public Builder positions(List<BlockPos> plannedGroundPositions) {
            this.plannedGroundPositions = plannedGroundPositions != null ? plannedGroundPositions : List.of();
            return this;
        }

        public Builder targetStates(Map<BlockPos, BlockState> targetBlockStates) {
            this.targetBlockStates = targetBlockStates != null ? targetBlockStates : Map.of();
            return this;
        }

        public Builder foliage(Map<BlockPos, List<BlockPos>> foliageToClear) {
            this.foliageToClear = foliageToClear != null ? foliageToClear : Map.of();
            return this;
        }

        public Builder creative(boolean isCreative) {
            this.isCreative = isCreative;
            return this;
        }

        public Builder buildMode(BuildMode buildMode) {
            this.buildMode = buildMode;
            return this;
        }

        public Builder dimension(ResourceKey<Level> dimension) {
            this.dimension = dimension;
            return this;
        }

        public Builder preset(PathPreset preset) {
            this.preset = preset;
            return this;
        }

        public Builder boundToolId(Identifier boundToolId) {
            this.boundToolId = boundToolId;
            return this;
        }

        public Builder allowPaletteBlockMatch(boolean allowPaletteBlockMatch) {
            this.allowPaletteBlockMatch = allowPaletteBlockMatch;
            return this;
        }

        public Builder personalPreset(boolean personalPreset) {
            this.personalPreset = personalPreset;
            return this;
        }

        public PathBuildTask build() {
            return new PathBuildTask(this);
        }
    }

    public static Builder builder(UUID playerId) {
        return new Builder(playerId);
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
    private volatile String pausedMissingToolType = null;
    private String lastEquippedToolKey = null;
    private ItemStack lastEquippedToolRef = null;

    protected PathBuildTask(Builder builder) {
        this.playerId = Objects.requireNonNull(builder.playerId, "playerId must not be null");
        this.plannedGroundPositions = List.copyOf(builder.plannedGroundPositions);
        this.targetBlockStates = Map.copyOf(builder.targetBlockStates);
        this.foliageToClear = Map.copyOf(builder.foliageToClear);
        this.isCreative = builder.isCreative;
        this.buildMode = builder.buildMode != null
                ? builder.buildMode
                : (this.isCreative ? BuildMode.INSTANT : BuildMode.PROXIMITY);
        this.dimension = builder.dimension;
        this.preset = builder.preset;
        this.boundToolId = builder.boundToolId != null
                ? builder.boundToolId
                : PlayerPaveletData.getDefaultBoundTool();
        this.allowPaletteBlockMatch = builder.allowPaletteBlockMatch;
        this.personalPreset = builder.personalPreset != null
                ? builder.personalPreset
                : !this.allowPaletteBlockMatch;
        this.remainingPositions = new LinkedHashSet<>(this.plannedGroundPositions);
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
        this.pausedMissingToolType = null;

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
        boolean enforceToolChecks = !isCreative && isToolCheckEnforced(serverPlayer)
                && (requireToolType || shouldConsumeDurability);

        while (!remainingPositions.isEmpty() && attemptedCount < budget && !cancelled) {
            BlockPos groundPos = selectNextPosition(
                    world, serverLevel, serverPlayer, container, reachDistance,
                    useProgressiveMaterials, enforceToolChecks, requireToolType, shouldConsumeDurability);
            if (groundPos == null) {
                break;
            }

            if (serverLevel != null && !serverLevel.hasChunkAt(groundPos)) {
                if (buildMode == BuildMode.PROXIMITY) {
                    break;
                }
                // In INSTANT mode, skip and refund unloaded positions so the queue never stalls forever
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

                // Re-validate world safety and Survival placeability before mutating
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
                        TagKey<Item> requiredTag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
                        if (requiredTag != null) {
                            String toolKey = requiredTag.location().getPath();
                            if (enforceToolChecks) {
                                ItemStack preferred = toolKey.equals(this.lastEquippedToolKey) ? this.lastEquippedToolRef : null;
                                activeTool = acquireToolForTag(
                                        serverPlayer, container, activeTool, currentState, targetState, requiredTag, preferred);
                                if (activeTool == null) {
                                    this.pausedMissingToolType = toolKey;
                                    clearEquippedToolTracking();
                                    break;
                                }
                                recordEquippedTool(toolKey, activeTool);
                            }
                            shouldWearTool = shouldConsumeDurability && activeTool != null && !activeTool.isEmpty();
                        }
                    } else if (!isCreative && shouldConsumeDurability) {
                        if (enforceToolChecks) {
                            String toolKey = ToolRequirementResolver.GENERIC_TOOL_TYPE;
                            ItemStack preferred = toolKey.equals(this.lastEquippedToolKey) ? this.lastEquippedToolRef : null;
                            activeTool = acquireAnyMiningTool(serverPlayer, container, activeTool, boundToolId, preferred);
                            if (activeTool == null) {
                                this.pausedMissingToolType = toolKey;
                                clearEquippedToolTracking();
                                break;
                            }
                            if (!activeTool.isEmpty()) {
                                recordEquippedTool(toolKey, activeTool);
                            }
                            shouldWearTool = !activeTool.isEmpty();
                        } else if (activeTool != null && !activeTool.isEmpty()) {
                            shouldWearTool = true;
                        }
                    }

                    if (progressiveNeededItem != null && !InventoryValidator.deductMaterial(container, progressiveNeededItem, 1)) {
                        this.pausedMissingItem = progressiveNeededItem;
                        break;
                    }

                    if (shouldWearTool) {
                        PathTaskToolHelper.applyToolWear(serverPlayer, activeTool);
                        woreTool = true;
                    }

                    // Clear foliage before replacing ground so non-soil targets (e.g. dirt_path/cobblestone)
                    // do not pop off surface plants via neighbor updates before Creative snapshotting runs
                    if (foliage != null && !foliage.isEmpty()) {
                        clearValidFoliageSafely(world, serverLevel, serverPlayer, foliage);
                    }

                    if (isCreative) {
                        recordedChanges.add(new BlockChangeSnapshot(groundPos, currentState, targetState));
                    }
                    world.setBlock(groundPos, targetState, Block.UPDATE_ALL);
                } else if (foliage != null && !foliage.isEmpty()) {
                    clearValidFoliageSafely(world, serverLevel, serverPlayer, foliage);
                }

                remainingPositions.remove(groundPos);
                deductedItemsByPos.remove(groundPos);
                attemptedCount++;
                executedCount++;
                toolStack = activeTool;

                boolean toolBrokenWithoutSpare = false;
                if (woreTool && activeTool != null && activeTool.isEmpty() && serverPlayer != null) {
                    ItemStack replacement = PathTaskToolHelper.findPostPlacementReplacement(
                            serverPlayer, activeTool, currentState, targetState,
                            requireToolType, boundToolId, !remainingPositions.isEmpty()
                    );
                    if (replacement == null) {
                        clearEquippedToolTracking();
                        toolBrokenWithoutSpare = true;
                    } else if (!replacement.isEmpty()) {
                        this.lastEquippedToolRef = replacement;
                        toolStack = replacement;
                    } else {
                        clearEquippedToolTracking();
                    }
                }

                if (buildMode == BuildMode.PROXIMITY) {
                    cooldownTicks = toolBrokenWithoutSpare ? 0 : tickCooldown;
                }
            } else {
                remainingPositions.remove(groundPos);
                deductedItemsByPos.remove(groundPos);
                attemptedCount++;
                executedCount++;
            }
        }

        flushSkippedRefundsAndNotifications(serverPlayer, container, skippedRefunds, hadProtectedSkip, hadUnloadedSkip);

        if (isComplete()) {
            commitCreativeHistoryIfNeeded(world);
        }

        return executedCount;
    }

    protected boolean isToolCheckEnforced(ServerPlayer serverPlayer) {
        return serverPlayer != null;
    }

    protected ItemStack acquireToolForTag(
            ServerPlayer serverPlayer,
            Container container,
            ItemStack activeTool,
            BlockState currentState,
            BlockState targetState,
            TagKey<Item> requiredTag,
            ItemStack preferredActiveTool
    ) {
        if (serverPlayer != null) {
            return PathTaskToolHelper.selectBestToolForTag(
                    serverPlayer, currentState, targetState, preferredActiveTool);
        }
        if (container == null) {
            return null;
        }
        int slot = ToolRequirementResolver.findMatchingTool(container, requiredTag);
        return slot >= 0 ? container.getItem(slot) : null;
    }

    protected ItemStack acquireAnyMiningTool(
            ServerPlayer serverPlayer,
            Container container,
            ItemStack activeTool,
            Identifier boundToolId,
            ItemStack preferredActiveTool
    ) {
        if (serverPlayer != null) {
            return PathTaskToolHelper.selectBestAnyTool(
                    serverPlayer, boundToolId, preferredActiveTool);
        }
        if (boundToolId != null && !ToolRequirementResolver.isBoundToolDamageable(container, boundToolId)) {
            return ItemStack.EMPTY;
        }
        if (container == null) {
            return null;
        }
        int slot = ToolRequirementResolver.findMatchingAnyTool(container, boundToolId);
        return slot >= 0 ? container.getItem(slot) : null;
    }

    private void recordEquippedTool(String toolKey, ItemStack equipped) {
        this.lastEquippedToolKey = toolKey;
        this.lastEquippedToolRef = equipped;
    }

    private void clearEquippedToolTracking() {
        this.lastEquippedToolKey = null;
        this.lastEquippedToolRef = null;
    }

    private BlockPos selectNextPosition(
            LevelAccessor world,
            ServerLevel serverLevel,
            ServerPlayer serverPlayer,
            Container container,
            double reachDistance,
            boolean useProgressiveMaterials,
            boolean enforceToolChecks,
            boolean requireToolType,
            boolean shouldConsumeDurability
    ) {
        boolean smartFilter = useProgressiveMaterials || enforceToolChecks;
        if (buildMode == BuildMode.PROXIMITY && serverPlayer != null) {
            return findClosestBuildableBlock(
                    serverPlayer.position(), reachDistance, world, serverLevel, container,
                    useProgressiveMaterials, enforceToolChecks, requireToolType, shouldConsumeDurability);
        }
        if (smartFilter) {
            return findNextBuildableBlock(
                    world, serverLevel, container,
                    useProgressiveMaterials, enforceToolChecks, requireToolType, shouldConsumeDurability);
        }
        return remainingPositions.iterator().next();
    }

    private void flushSkippedRefundsAndNotifications(
            ServerPlayer serverPlayer,
            Container container,
            Map<Item, Integer> skippedRefunds,
            boolean hadProtectedSkip,
            boolean hadUnloadedSkip
    ) {
        if (skippedRefunds != null && !skippedRefunds.isEmpty()) {
            if (serverPlayer != null) {
                ContainerDepositHelper.refundToPlayer(serverPlayer, skippedRefunds);
            } else if (container != null) {
                ContainerDepositHelper.refundToContainer(container, skippedRefunds);
            }
        }

        if (hadProtectedSkip && serverPlayer != null && !protectedSkipNotified) {
            protectedSkipNotified = true;
            serverPlayer.sendSystemMessage(
                    progressiveMaterialDeduction
                            ? PaveletMessages.warn("pavelet.hud.skipped_protected",
                                    "Some protected or modified positions were skipped.")
                            : PaveletMessages.warn("pavelet.hud.skipped_protected_refund",
                                    "Some protected or modified positions were skipped and their materials were refunded."),
                    false);
        }
        if (hadUnloadedSkip && serverPlayer != null && !unloadedSkipNotified) {
            unloadedSkipNotified = true;
            serverPlayer.sendSystemMessage(
                    progressiveMaterialDeduction
                            ? PaveletMessages.warn("pavelet.hud.skipped_unloaded",
                                    "Some positions in unloaded chunks were skipped.")
                            : PaveletMessages.warn("pavelet.hud.skipped_unloaded_refund",
                                    "Some positions in unloaded chunks were skipped and their materials were refunded."),
                    false);
        }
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
     * Safety guard checking that a ground block has not been replaced with an ore,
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
     * Re-validates foliage positions, checks claim/spawn protection atomically for DoublePlantBlock halves,
     * snapshots Creative states before destruction, and removes blocks top-down.
     */
    private void clearValidFoliageSafely(
            LevelAccessor world,
            ServerLevel serverLevel,
            ServerPlayer serverPlayer,
            List<BlockPos> plannedFoliage
    ) {
        LinkedHashMap<BlockPos, BlockState> validFoliage = new LinkedHashMap<>();
        for (BlockPos pos : plannedFoliage) {
            if (pos == null) continue;
            if (serverLevel != null && !serverLevel.hasChunkAt(pos)) continue;
            BlockState state = world.getBlockState(pos);
            if (!FoliageClearer.isReplaceableFoliage(state)) {
                continue;
            }
            validFoliage.put(pos.immutable(), state);
        }

        if (validFoliage.isEmpty()) {
            return;
        }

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

        // Snapshot all states before destroying anything so upper halves of DoublePlantBlock are not read as AIR
        if (isCreative) {
            for (BlockPos pos : allowedPositions) {
                BlockState beforeState = validFoliage.get(pos);
                if (beforeState != null && !beforeState.isAir()) {
                    recordedChanges.add(new BlockChangeSnapshot(pos, beforeState, Blocks.AIR.defaultBlockState()));
                }
            }
        }

        // Destroy top-down so upper halves are removed cleanly before lower halves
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

    public String getPausedMissingToolType() {
        return pausedMissingToolType;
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
            boolean checkProgressiveMaterials,
            boolean enforceToolChecks,
            boolean requireToolType,
            boolean shouldConsumeDurability
    ) {
        BlockPos closestBuildable = null;
        double minBuildableDistSq = Double.MAX_VALUE;
        BlockPos closestFallback = null;
        double minFallbackDistSq = Double.MAX_VALUE;
        double reachSq = reachDistance * reachDistance;
        boolean smartFilter = checkProgressiveMaterials || enforceToolChecks;
        Map<Item, Boolean> itemAvailability = checkProgressiveMaterials ? new HashMap<>() : null;
        Map<String, Boolean> toolAvailability = enforceToolChecks ? new HashMap<>() : null;

        for (BlockPos pos : remainingPositions) {
            double distSq = Vec3.atCenterOf(pos).distanceToSqr(playerPos);
            if (distSq > reachSq) {
                continue;
            }
            if (closestFallback == null || distSq < minFallbackDistSq) {
                minFallbackDistSq = distSq;
                closestFallback = pos;
            }
            if (!smartFilter) {
                continue;
            }
            if (canExecuteBlockNow(pos, world, serverLevel, container,
                    checkProgressiveMaterials, enforceToolChecks, requireToolType, shouldConsumeDurability,
                    itemAvailability, toolAvailability)) {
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
            Container container,
            boolean checkProgressiveMaterials,
            boolean enforceToolChecks,
            boolean requireToolType,
            boolean shouldConsumeDurability
    ) {
        if (remainingPositions.isEmpty()) {
            return null;
        }
        Map<Item, Boolean> itemAvailability = checkProgressiveMaterials ? new HashMap<>() : null;
        Map<String, Boolean> toolAvailability = enforceToolChecks ? new HashMap<>() : null;
        BlockPos first = null;
        for (BlockPos pos : remainingPositions) {
            if (first == null) {
                first = pos;
            }
            if (canExecuteBlockNow(pos, world, serverLevel, container,
                    checkProgressiveMaterials, enforceToolChecks, requireToolType, shouldConsumeDurability,
                    itemAvailability, toolAvailability)) {
                return pos;
            }
        }
        return first;
    }

    private boolean canExecuteBlockNow(
            BlockPos pos,
            LevelAccessor world,
            ServerLevel serverLevel,
            Container container,
            boolean checkProgressiveMaterials,
            boolean enforceToolChecks,
            boolean requireToolType,
            boolean shouldConsumeDurability,
            Map<Item, Boolean> itemAvailability,
            Map<String, Boolean> toolAvailability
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
        if (checkProgressiveMaterials) {
            Item needed = InventoryValidator.getRequiredItem(currentState, targetState);
            if (needed != null && needed != Items.AIR) {
                if (container == null) {
                    return false;
                }
                if (!itemAvailability.computeIfAbsent(needed, item -> InventoryValidator.countItem(container, item) >= 1)) {
                    return false;
                }
            }
        }
        if (enforceToolChecks) {
            if (requireToolType) {
                TagKey<Item> tag = ToolRequirementResolver.getRequiredToolTag(currentState, targetState);
                if (tag != null) {
                    if (container == null) {
                        return false;
                    }
                    String key = tag.location().getPath();
                    return toolAvailability.computeIfAbsent(
                            key, k -> ToolRequirementResolver.findMatchingTool(container, tag) >= 0);
                }
            } else if (shouldConsumeDurability && ToolRequirementResolver.isBoundToolDamageable(container, boundToolId)) {
                if (container == null) {
                    return false;
                }
                return toolAvailability.computeIfAbsent(
                        ToolRequirementResolver.GENERIC_TOOL_TYPE,
                        k -> ToolRequirementResolver.findMatchingAnyTool(container, boundToolId) >= 0);
            }
        }
        return true;
    }

    public synchronized int executeBatch(ServerLevel world, ServerPlayer player, int budget) {
        Container container = (player != null && !isCreative) ? player.getInventory() : null;
        ItemStack toolStack = (player != null && !isCreative) ? player.getMainHandItem() : ItemStack.EMPTY;
        return executeBatch(world, container, toolStack, budget, player);
    }

    public synchronized void cancel() {
        this.cancelled = true;
        this.pausedMissingItem = null;
        this.pausedMissingToolType = null;
        clearEquippedToolTracking();
        commitCreativeHistoryIfNeeded(null);
    }

    public synchronized void cancel(ServerPlayer player, LevelAccessor world) {
        this.cancelled = true;
        this.pausedMissingItem = null;
        this.pausedMissingToolType = null;
        clearEquippedToolTracking();
        commitCreativeHistoryIfNeeded(world);
        refundRemainingMaterials(player, world);
    }

    public synchronized boolean isComplete() { return cancelled || remainingPositions.isEmpty(); }
    public UUID getPlayerId() { return playerId; }
    public BuildMode getBuildMode() { return buildMode; }
    public ResourceKey<Level> getDimension() { return dimension; }
    public Identifier getBoundToolId() { return boundToolId; }
    public boolean isPersonalPreset() { return personalPreset; }
    public synchronized int getSkippedCount() { return skippedCount; }
    public synchronized int getCurrentProgressIndex() { return Math.max(0, plannedGroundPositions.size() - remainingPositions.size() - skippedCount); }
    public synchronized int getEffectiveTotalBlocks() { return Math.max(0, plannedGroundPositions.size() - skippedCount); }
    public synchronized Set<BlockPos> getRemainingPositions() { return Collections.unmodifiableSet(remainingPositions); }
    public int getTotalBlocks() { return plannedGroundPositions.size(); }
    public boolean isCancelled() { return cancelled; }
    public boolean isCreative() { return isCreative; }
    public List<BlockPos> getPlannedGroundPositions() { return plannedGroundPositions; }
}
