package com.pavelet.server.interaction;

import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.core.generator.PathGenerator;
import com.pavelet.core.generator.PathPlanResult;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import com.pavelet.network.s2c.SyncPlayerDataPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.server.permission.PaveletPermissions;
import com.pavelet.server.session.ServerWaypointSession;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Handles server-side player interactions, suppresses vanilla tool flattening,
 * re-validates reach distance / line-of-sight, and dispatches network payloads.
 */
public final class ServerInteractionHandler {

    private ServerInteractionHandler() {}

    /**
     * Registers vanilla interaction interception callbacks and C2S network payload receivers.
     */
    public static void registerInteractionHandlers() {
        UseBlockCallback.EVENT.register(ServerInteractionHandler::onUseBlock);
        net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register(ServerInteractionHandler::onAttackBlock);
        registerNetworkReceivers();
    }

    /**
     * Returns true if the player's current gamemode permits world modification (not Spectator and mayBuild).
     */
    public static boolean canPlayerModifyWorld(Player player) {
        return player != null && !player.isSpectator() && player.mayBuild();
    }

    /**
     * Returns true if server-side AttackBlockCallback should suppress Shift + Left-Click mining.
     * Only Pavelet clients bind Shift + Left-Click to toggle mode; Vanilla clients use commands
     * and must not have START_DESTROY_BLOCK cancelled (which causes ServerPlayerGameMode destroyPos mismatches).
     */
    public static boolean shouldCancelShiftAttackBlock(boolean hasPaveletClient) {
        return hasPaveletClient;
    }

    /**
     * Protects blocks from mining when Pavelet clients crouch + Left-Click with a bound tool to toggle mode.
     * Always passes through for Vanilla clients so normal crouch-digging never desyncs ServerPlayerGameMode.
     */
    public static InteractionResult onAttackBlock(Player player, Level world, InteractionHand hand, BlockPos pos, net.minecraft.core.Direction direction) {
        if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer serverPlayer) || !serverPlayer.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (!canPlayerModifyWorld(serverPlayer) || !PaveletPermissions.check(serverPlayer, PaveletPermissions.PAVELET_USE, 0)) {
            return InteractionResult.PASS;
        }
        ItemStack held = serverPlayer.getItemInHand(hand);
        PlayerPaveletData data = getPlayerData(serverPlayer);
        if (!isBoundTool(held, data)) {
            return InteractionResult.PASS;
        }
        boolean hasPaveletClient = ServerPlayNetworking.canSend(serverPlayer, SyncPlayerDataPayload.TYPE);
        return shouldCancelShiftAttackBlock(hasPaveletClient) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /**
     * Returns true if server-side UseBlockCallback should execute waypoint add/confirm directly.
     * Pavelet clients send explicit WaypointActionPayload packets, so only Vanilla clients
     * without Pavelet networking rely on vanilla UseBlockCallback for waypoint actions.
     */
    public static boolean shouldHandleVanillaUseBlockWaypoint(boolean hasPaveletClient) {
        return !hasPaveletClient;
    }

    /**
     * Returns true if server-side UseBlockCallback should cancel a modded client's main-hand block use.
     * When auto-build is allowed, Pavelet handles tool right-clicks via C2S packets and suppresses vanilla use.
     * When auto-build is disabled (Visual Blueprint only in Survival), unlocked clicks are already suppressed
     * client-side, so any arriving server packet comes from a LOCKED Blueprint stencil and must PASS so
     * manual shovel flattening / block placement works on the server.
     */
    public static boolean shouldSuppressModdedUseBlock(boolean hasPaveletClient, boolean canAutoBuild) {
        return hasPaveletClient && canAutoBuild;
    }

    /**
     * Returns true if server-side UseBlockCallback should block a Vanilla client's simultaneous OFF_HAND
     * block use when their MAIN_HAND holds an active Pavelet bound tool (preventing off-hand torches/blocks
     * from placing on non-flattenable blocks like stone alongside waypoint addition).
     */
    public static boolean shouldSuppressVanillaOffHandUse(
            boolean hasPaveletClient,
            boolean isOffHand,
            boolean mainHandPaveletActive
    ) {
        return !hasPaveletClient && isOffHand && mainHandPaveletActive;
    }

    /**
     * Intercepts Right-Click on blocks to suppress vanilla actions when Pavelet is active,
     * and handles waypoint add/confirm for Vanilla clients that do not send WaypointActionPayload.
     */
    public static InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult) {
        if (world.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (!canPlayerModifyWorld(serverPlayer)
                || !PaveletPermissions.check(serverPlayer, PaveletPermissions.PAVELET_WAYPOINT_USE, 0)) {
            return InteractionResult.PASS;
        }
        PlayerPaveletData data = getPlayerData(serverPlayer);
        boolean hasPaveletClient = ServerPlayNetworking.canSend(serverPlayer, com.pavelet.network.s2c.SyncWaypointsPayload.TYPE);

        if (hand != InteractionHand.MAIN_HAND) {
            boolean mainActive = isPaveletActive(serverPlayer.getMainHandItem(), data);
            return shouldSuppressVanillaOffHandUse(hasPaveletClient, hand == InteractionHand.OFF_HAND, mainActive)
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        }

        ItemStack heldItem = serverPlayer.getItemInHand(hand);
        if (!isPaveletActive(heldItem, data)) {
            return InteractionResult.PASS;
        }

        // Pavelet clients drive waypoint actions via WaypointActionPayload; suppress vanilla tool flattening
        // when auto-build is enabled, while allowing manual shovel flattening for locked Visual Blueprints
        // when Survival auto-build is disabled on the server.
        if (!shouldHandleVanillaUseBlockWaypoint(hasPaveletClient)) {
            boolean isCreative = serverPlayer.isCreative() || serverPlayer.getAbilities().instabuild;
            boolean canAutoBuild = canPlayerAutoBuild(isCreative, com.pavelet.config.PaveletConfig.getInstance().allowSurvivalAutoBuild);
            return shouldSuppressModdedUseBlock(true, canAutoBuild) ? InteractionResult.FAIL : InteractionResult.PASS;
        }
        sendVanillaClientHintIfNeeded(serverPlayer);

        BlockPos targetPos = hitResult.getBlockPos();
        ServerWaypointSession session = ServerWaypointSession.getSession(serverPlayer.getUUID());
        if (!isWithinReach(serverPlayer, targetPos)) {
            serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] Waypoint out of reach!"), true);
            if (serverPlayer.level() instanceof ServerLevel sl) {
                sl.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            }
            syncWaypoints(serverPlayer, session);
            return InteractionResult.FAIL;
        }

        var resolved = com.pavelet.server.session.ServerCustomPresetManager.resolvePreset(serverPlayer, data.activePreset());
        PathPreset preset = resolved.preset();
        if (resolved.missingOrDisallowed() || preset == null) {
            setPlayerData(serverPlayer, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
            preset = PathPresetManager.getPreset(PlayerPaveletData.DEFAULT_PRESET);
        }
        if (preset == null || !(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        if (serverPlayer.isShiftKeyDown()) {
            handlePathConfirmWithResult(serverPlayer, session, preset, data.radiusOverride(), !resolved.isPersonal());
        } else {
            ServerWaypointSession.AddWaypointStatus status = session.addWaypointWithStatus(targetPos);
            if (status == ServerWaypointSession.AddWaypointStatus.ADDED) {
                syncWaypoints(serverPlayer, session);
                broadcastCoopWaypoints(serverPlayer, session, false);
                serverPlayer.sendSystemMessage(Component.translatableWithFallback(
                        "pavelet.hud.waypoint_added",
                        "§7[§6Pavelet§7] Waypoint #%s added at %s",
                        session.size(), targetPos.toShortString()), true);
                // Vanilla clients do not play local client-side Pavelet sounds, so play to everyone including serverPlayer
                serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                        net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f);
            } else {
                sendWaypointRejectionFeedback(serverPlayer, status);
                serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
                syncWaypoints(serverPlayer, session);
            }
        }

        return InteractionResult.SUCCESS;
    }

    private static final java.util.Map<java.util.UUID, Long> lastConfirmTimes = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<java.util.UUID, Long> lastOverridePromptTimes = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<java.util.UUID> vanillaClientHintSent = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final String VANILLA_CLIENT_HINT_TEXT =
            "§7[§6Pavelet§7] §eTip: Install the Pavelet mod on your client to see live 3D path previews and block holograms.";
    private static final long CONFIRM_DEBOUNCE_MS = 400L;
    private static final long OVERRIDE_CONFIRM_WINDOW_MS = 5000L;

    /**
     * Pure once-per-session gate determining whether a Vanilla client should receive the 3D-preview mod tip.
     */
    public static boolean shouldSendVanillaClientHint(boolean hasPaveletClient, java.util.UUID playerId) {
        if (hasPaveletClient || playerId == null) {
            return false;
        }
        return vanillaClientHintSent.add(playerId);
    }

    /**
     * Sends a brief one-time English chat tip when a Vanilla client first enables or uses Pavelet on a Pavelet server.
     */
    public static void sendVanillaClientHintIfNeeded(ServerPlayer player) {
        if (player == null) {
            return;
        }
        boolean hasPaveletClient = ServerPlayNetworking.canSend(player, SyncPresetsPayload.TYPE);
        if (shouldSendVanillaClientHint(hasPaveletClient, player.getUUID())) {
            player.sendSystemMessage(Component.literal(VANILLA_CLIENT_HINT_TEXT), false);
        }
    }

    /**
     * Clears any pending override prompt timestamp for a player (e.g. after manual cancel).
     */
    public static void clearOverridePrompt(java.util.UUID playerId) {
        if (playerId != null) {
            lastOverridePromptTimes.remove(playerId);
        }
    }

    /**
     * Handles waypoint spline confirmation, validating materials and providing detailed feedback on failure.
     */
    public static void handlePathConfirm(ServerPlayer serverPlayer, ServerWaypointSession session, PathPreset preset, int radiusOverride) {
        handlePathConfirmWithResult(serverPlayer, session, preset, radiusOverride);
    }

    /**
     * Immutable result of an atomic escrow transfer calculation when overriding an active Survival build task.
     * Ensures reused materials never spill onto the ground on a full inventory and avoids cancelling Path 1
     * if Path 2's net additional deduction fails.
     */
    public record EscrowTransfer(Map<Item, Integer> netToDeduct, Map<Item, Integer> netToRefund) {}

    /**
     * Computes exact net deduction from inventory and net surplus refund to player given Path 2's material
     * requirements and Path 1's remaining refundable escrow credits.
     */
    public static EscrowTransfer computeEscrowTransfer(Map<Item, Integer> path2Reqs, Map<Item, Integer> escrowCredits) {
        Map<Item, Integer> netDeduct = new java.util.LinkedHashMap<>();
        Map<Item, Integer> netRefund = new java.util.LinkedHashMap<>();

        java.util.Set<Item> allItems = new java.util.LinkedHashSet<>();
        if (path2Reqs != null) allItems.addAll(path2Reqs.keySet());
        if (escrowCredits != null) allItems.addAll(escrowCredits.keySet());

        for (Item item : allItems) {
            if (item == null || item == net.minecraft.world.item.Items.AIR) continue;
            int needed = path2Reqs != null ? Math.max(0, path2Reqs.getOrDefault(item, 0)) : 0;
            int credit = escrowCredits != null ? Math.max(0, escrowCredits.getOrDefault(item, 0)) : 0;
            if (needed > credit) {
                netDeduct.put(item, needed - credit);
            } else if (credit > needed) {
                netRefund.put(item, credit - needed);
            }
        }
        return new EscrowTransfer(
                java.util.Collections.unmodifiableMap(netDeduct),
                java.util.Collections.unmodifiableMap(netRefund)
        );
    }

    /**
     * Returns true if the player is permitted to start automated path placement on this server.
     * Creative players are always allowed; Survival players require {@code allowSurvivalAutoBuild}.
     */
    public static boolean canPlayerAutoBuild(boolean isCreative, boolean allowSurvivalAutoBuild) {
        return isCreative || allowSurvivalAutoBuild;
    }

    /**
     * Handles waypoint spline confirmation and returns true if construction started or the override prompt was issued.
     */
    public static boolean handlePathConfirmWithResult(ServerPlayer serverPlayer, ServerWaypointSession session, PathPreset preset, int radiusOverride) {
        return handlePathConfirmWithResult(serverPlayer, session, preset, radiusOverride, true);
    }

    /**
     * Handles waypoint spline confirmation with explicit control over palette block ground matching.
     */
    public static boolean handlePathConfirmWithResult(
            ServerPlayer serverPlayer,
            ServerWaypointSession session,
            PathPreset preset,
            int radiusOverride,
            boolean allowPaletteBlockMatch
    ) {
        if (serverPlayer == null || session == null) {
            return false;
        }

        long now = System.currentTimeMillis();
        if (now - lastConfirmTimes.getOrDefault(serverPlayer.getUUID(), 0L) < CONFIRM_DEBOUNCE_MS) {
            return false;
        }
        lastConfirmTimes.put(serverPlayer.getUUID(), now);

        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        if (!canPlayerModifyWorld(serverPlayer)) {
            serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] Path construction is disabled in Spectator or Adventure mode!"), true);
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            return false;
        }

        if (!PaveletPermissions.check(serverPlayer, PaveletPermissions.PAVELET_WAYPOINT_USE, 0)) {
            serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] You do not have permission to construct paths!"), true);
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            return false;
        }

        if (session.size() < 2) {
            serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] Need at least 2 waypoints to confirm path!"), true);
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            return false;
        }

        if (preset == null) {
            serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] Invalid or missing path preset!"), true);
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            return false;
        }

        boolean isCreative = serverPlayer.isCreative() || serverPlayer.getAbilities().instabuild;
        if (!canPlayerAutoBuild(isCreative, com.pavelet.config.PaveletConfig.getInstance().allowSurvivalAutoBuild)) {
            serverPlayer.sendSystemMessage(Component.translatableWithFallback(
                    "pavelet.hud.survival_autobuild_disabled",
                    "§7[§6Pavelet§7] §eSurvival auto-build is disabled on this server. Use Shift+RMB to lock visual Blueprint stencil."), true);
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            syncWaypoints(serverPlayer, session);
            return false;
        }

        Optional<PathBuildTask> existingTaskOpt = PathBuildQueue.getInstance().getActiveTask(serverPlayer.getUUID())
                .filter(t -> !t.isComplete());
        boolean overridingExisting = existingTaskOpt.isPresent();

        if (overridingExisting) {
            long lastPrompt = lastOverridePromptTimes.getOrDefault(serverPlayer.getUUID(), 0L);
            if (now - lastPrompt > OVERRIDE_CONFIRM_WINDOW_MS) {
                lastOverridePromptTimes.put(serverPlayer.getUUID(), now);
                serverPlayer.sendSystemMessage(Component.translatableWithFallback(
                        "pavelet.hud.previous_task_active_warning",
                        "§7[§6Pavelet§7] §ePrevious path still building! Confirm again within 5s to cancel and start."), true);
                serverPlayer.sendSystemMessage(ServerFeedbackFormatter.createPreviousTaskWarningChat(), false);
                serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BELL.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.2f);
                syncWaypoints(serverPlayer, session);
                return true;
            }
            lastOverridePromptTimes.remove(serverPlayer.getUUID());
        }

        // Compute escrow credits only if the active task being overridden had upfront deductions
        Map<Item, Integer> escrowCredits = Map.of();
        ServerLevel prevWorld = serverLevel;
        boolean previousHadUpfrontDeductions = false;
        if (overridingExisting) {
            PathBuildTask prevTask = existingTaskOpt.get();
            previousHadUpfrontDeductions = prevTask.hasUpfrontDeductions();
            if (prevTask.getDimension() != null && !prevTask.getDimension().equals(serverLevel.dimension())
                    && serverLevel.getServer() != null) {
                ServerLevel resolved = serverLevel.getServer().getLevel(prevTask.getDimension());
                if (resolved != null) {
                    prevWorld = resolved;
                }
            }
            escrowCredits = prevTask.computeRemainingRefundMaterials(prevWorld);
        }

        List<BlockPos> waypoints = session.getWaypoints();
        PathPlanResult plan = PathGenerator.planSplinePath(
                serverLevel, serverPlayer, waypoints, preset, radiusOverride, escrowCredits, allowPaletteBlockMatch);

        if (plan.success()) {
            // Guard empty plans (0 valid replaceable ground blocks) so we never register a leaked
            // Amber Co-Op route or stuck ClientActiveBuildState that PathBuildQueue drops on next tick.
            if (plan.task() == null || plan.task().isComplete()) {
                serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                        net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
                serverPlayer.sendSystemMessage(Component.literal(
                        "§7[§6Pavelet§7] §eNo replaceable ground blocks found along this route."), true);
                session.clearWaypoints();
                syncWaypoints(serverPlayer, session);
                broadcastCoopWaypoints(serverPlayer, session, true);
                return false;
            }

            boolean requireMaterials = com.pavelet.config.PaveletConfig.getInstance().requireMaterialsInSurvival;

            boolean cancelledPrevious = false;
            if (overridingExisting) {
                cancelledPrevious = PathBuildQueue.getInstance().cancelAndRefundTask(serverPlayer, prevWorld);
            }

            // Deduct Survival materials progressively 1-by-1 at each block placement rather than upfront
            if (!isCreative && requireMaterials) {
                plan.task().enableProgressiveMaterialDeduction();
            }

            PathBuildQueue.getInstance().queueTask(plan.task(), serverPlayer, serverLevel);
            session.clearWaypoints();
            syncWaypoints(serverPlayer, session);
            if (!isCreative) {
                int effectiveRadius = radiusOverride > 0
                        ? Math.clamp(radiusOverride, PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS)
                        : preset.defaultRadius();
                // Sync personal 3D active build guide AND keep Amber "(Building)" Co-Op route visible to teammates
                syncActiveBuild(serverPlayer, waypoints, effectiveRadius, preset.id());
            } else {
                clearActiveBuildVisual(serverPlayer);
                broadcastCoopWaypoints(serverPlayer, session, true);
            }
            if (cancelledPrevious) {
                serverPlayer.sendSystemMessage(
                        ServerFeedbackFormatter.createPreviousTaskCancelledNotification(previousHadUpfrontDeductions), false);
            }
            serverPlayer.sendSystemMessage(Component.translatableWithFallback(
                    "pavelet.hud.waypoint_confirmed",
                    "§7[§6Pavelet§7] Path construction confirmed (%s waypoints)",
                    waypoints.size()), true);
            serverPlayer.sendSystemMessage(ServerFeedbackFormatter.createPathStartNotification(waypoints.size()), false);
            // Play to all nearby players INCLUDING serverPlayer (client waits for server validation before chime)
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.0f);
            return true;
        } else {
            serverLevel.playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.5f);
            if (plan.validationResult() != null && !plan.validationResult().passed()) {
                ServerFeedbackFormatter.sendMaterialError(serverPlayer, plan.validationResult().requirements());
            } else if (plan.durabilityValidation() != null && !plan.durabilityValidation().passed()) {
                ServerFeedbackFormatter.sendDurabilityError(serverPlayer, plan.durabilityValidation().summaries());
            } else if (plan.errorMessage() != null) {
                serverPlayer.sendSystemMessage(Component.literal("§c[Pavelet] " + plan.errorMessage()), true);
            }
            syncWaypoints(serverPlayer, session);
            return false;
        }
    }

    /**
     * Sends actionable feedback when a waypoint candidate is rejected by session or config limits.
     */
    public static void sendWaypointRejectionFeedback(ServerPlayer player, ServerWaypointSession.AddWaypointStatus status) {
        if (player == null || status == null || status == ServerWaypointSession.AddWaypointStatus.ADDED) {
            return;
        }
        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        Component message = switch (status) {
            case TOO_CLOSE -> Component.literal("§c[Pavelet] Waypoint too close to previous point (< 1.5 blocks)!");
            case SEGMENT_TOO_LONG -> Component.literal("§c[Pavelet] Segment exceeds max segment length (" + config.maxSegmentLength + " blocks)!");
            case TOTAL_LENGTH_EXCEEDED -> Component.literal("§c[Pavelet] Path exceeds max total length (" + config.maxTotalPathLength + " blocks)!");
            case MAX_WAYPOINTS_REACHED -> Component.literal("§c[Pavelet] Maximum waypoint limit reached (" + ServerWaypointSession.MAX_WAYPOINTS + ")!");
            default -> null;
        };
        if (message != null) {
            player.sendSystemMessage(message, true);
        }
    }

    /**
     * Sends the current list of active waypoints to the player client if supported.
     */
    public static void syncWaypoints(ServerPlayer player, ServerWaypointSession session) {
        if (player != null && session != null
                && ServerPlayNetworking.canSend(player, com.pavelet.network.s2c.SyncWaypointsPayload.TYPE)) {
            ServerPlayNetworking.send(player, new com.pavelet.network.s2c.SyncWaypointsPayload(session.getWaypoints()));
        }
    }

    /**
     * Broadcasts active waypoints to nearby team members within proximity range.
     */
    public static void broadcastCoopWaypoints(ServerPlayer builder, ServerWaypointSession session, boolean clear) {
        ServerCoopBroadcastHelper.broadcastCoopWaypoints(builder, session, clear);
    }

    /**
     * Syncs an active Survival build route so the builder keeps rendering a 3D guide of unbuilt blocks
     * and nearby teammates see the builder's active Amber "(Building)" Co-Op corridor.
     */
    public static void syncActiveBuild(ServerPlayer player, List<BlockPos> waypoints, int radius, Identifier presetId) {
        if (player == null || waypoints == null || waypoints.size() < 2) {
            return;
        }
        if (ServerPlayNetworking.canSend(player, SyncActiveBuildPayload.TYPE)) {
            ServerPlayNetworking.send(player, new SyncActiveBuildPayload(waypoints, radius, presetId, true));
        }
        ServerCoopBroadcastHelper.registerActiveBuild(player, waypoints, radius, presetId);
    }

    /**
     * Clears any active Survival build 3D guide on the builder's client and clears their Amber Co-Op build route.
     */
    public static void clearActiveBuildVisual(ServerPlayer player) {
        clearActiveBuildVisual(player, null);
    }

    /**
     * Clears any active Survival build 3D guide and broadcasts Co-Op clear to the explicit origin level when provided
     * (used on dimension-change fallbacks so origin-dimension teammates do not retain stale Amber routes).
     */
    public static void clearActiveBuildVisual(ServerPlayer player, ServerLevel explicitOriginLevel) {
        if (player == null) {
            return;
        }
        if (ServerPlayNetworking.canSend(player, SyncActiveBuildPayload.TYPE)) {
            ServerPlayNetworking.send(player, SyncActiveBuildPayload.clear());
        }
        ServerCoopBroadcastHelper.clearActiveBuild(player, explicitOriginLevel);
    }

    /**
     * Sends active player configuration data to the client if supported.
     */
    public static void syncPlayerData(ServerPlayer player, PlayerPaveletData data) {
        if (player != null && data != null
                && ServerPlayNetworking.canSend(player, SyncPlayerDataPayload.TYPE)) {
            ServerPlayNetworking.send(player, SyncPlayerDataPayload.fromData(data));
        }
    }

    /**
     * Sends authoritative server gameplay configuration to a Pavelet client if supported.
     */
    public static void syncServerConfig(ServerPlayer player) {
        if (player != null && ServerPlayNetworking.canSend(player, SyncServerConfigPayload.TYPE)) {
            ServerPlayNetworking.send(player, SyncServerConfigPayload.fromConfig(com.pavelet.config.PaveletConfig.getInstance(), player));
        }
    }

    /**
     * Registers server receivers for C2S payloads.
     */
    public static void registerNetworkReceivers() {
        ServerNetworkReceiverHandler.registerNetworkReceivers();
    }

    public static void removePlayer(java.util.UUID playerId) {
        if (playerId != null) {
            lastConfirmTimes.remove(playerId);
            lastOverridePromptTimes.remove(playerId);
            vanillaClientHintSent.remove(playerId);
            ServerCoopBroadcastHelper.removeActiveBuild(playerId);
            com.pavelet.server.session.ServerCustomPresetManager.clearPersonalPreset(playerId);
        }
    }

    /**
     * Clears all static server-side interaction caches (called on SERVER_STOPPED lifecycle reset).
     */
    public static void clearAllRuntimeState() {
        lastConfirmTimes.clear();
        lastOverridePromptTimes.clear();
        vanillaClientHintSent.clear();
        com.pavelet.server.session.ServerCustomPresetManager.clearAll();
    }

    /**
     * Validates whether a target block position is within the maximum reach distance of the player.
     */
    public static double getPlayerReachDistance(Player player) {
        return player == null ? 5.5 : player.blockInteractionRange() + 0.75;
    }

    public static boolean isWithinReach(ServerPlayer player, BlockPos targetPos) {
        if (player == null || targetPos == null) return false;
        double maxReach = getPlayerReachDistance(player);
        return player.getEyePosition().distanceToSqr(Vec3.atCenterOf(targetPos)) <= (maxReach * maxReach);
    }

    public static boolean isBoundTool(ItemStack heldItem, PlayerPaveletData data) {
        if (heldItem == null || heldItem.isEmpty()) return false;
        Identifier bound = (data != null && data.boundTool() != null) ? data.boundTool() : PlayerPaveletData.getDefaultBoundTool();
        return BuiltInRegistries.ITEM.getKey(heldItem.getItem()).equals(bound);
    }

    public static boolean isPaveletActive(ItemStack heldItem, PlayerPaveletData data) {
        return data != null && data.enabled() && heldItem != null && !heldItem.isEmpty() && isBoundTool(heldItem, data);
    }

    public static PlayerPaveletData getPlayerData(ServerPlayer player) {
        PlayerPaveletData fallback = PlayerPaveletData.createDefault();
        return (player == null || PlayerPaveletData.ATTACHMENT == null) ? fallback
                : player.getAttachedOrElse(PlayerPaveletData.ATTACHMENT, fallback);
    }

    public static void setPlayerData(ServerPlayer player, PlayerPaveletData data) {
        if (player != null && PlayerPaveletData.ATTACHMENT != null && data != null) {
            player.setAttached(PlayerPaveletData.ATTACHMENT, data);
            syncPlayerData(player, data);
        }
    }
}
