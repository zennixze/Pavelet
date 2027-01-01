package com.pavelet.client.interaction;

import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.ToggleModePayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.server.session.ServerWaypointSession;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;

/**
 * Handles client-side user interactions with path tools, managing the client waypoint session,
 * Blueprint stencil lock/unlock, instant preview updates, and sending network payloads to the server.
 */
public final class ClientInteractionHandler {

    public static final double MIN_WAYPOINT_DISTANCE_SQ = 1.5 * 1.5;

    private static boolean registered = false;

    private ClientInteractionHandler() {}

    /**
     * Registers client-side block use, item use callbacks, and auto-pick tick handler.
     */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;

        ClientPreAttackCallback.EVENT.register(ClientInteractionHandler::onClientPreAttack);
        UseBlockCallback.EVENT.register(ClientInteractionHandler::onClientUseBlock);
        UseItemCallback.EVENT.register(ClientInteractionHandler::onClientUseItem);
        AttackBlockCallback.EVENT.register(ClientInteractionHandler::onClientAttackBlock);
        ClientTickEvents.END_CLIENT_TICK.register(BlueprintAutoPickHandler::onClientTick);
    }

    private static long lastToggleTimestamp = 0L;
    private static final long TOGGLE_COOLDOWN_MS = 300L;
    private static long lastConfirmTimestamp = 0L;
    private static final long CONFIRM_DEBOUNCE_MS = 200L;
    public static final long BUILD_CONFIRM_WINDOW_MS = 3000L;
    private static volatile long pendingBuildConfirmExpiryMs = 0L;
    private static volatile int pendingBuildConfirmFingerprint = 0;

    /**
     * Clears any armed 2-step Shift+RMB build confirmation state.
     */
    public static void resetPendingBuildConfirm() {
        pendingBuildConfirmExpiryMs = 0L;
        pendingBuildConfirmFingerprint = 0;
    }

    /**
     * Computes a route fingerprint so modifying waypoints, preset, or radius invalidates any armed confirmation.
     */
    public static int computeBuildConfirmFingerprint(List<BlockPos> waypoints, Identifier presetId, int radius) {
        return Objects.hash(waypoints, presetId, radius);
    }

    /**
     * Evaluates the 2-step Shift+RMB build confirmation state machine (convenience overload with no active build).
     */
    public static boolean consumeOrArmBuildConfirm(boolean confirmBeforeBuild, int routeFingerprint, long nowMs) {
        return consumeOrArmBuildConfirm(confirmBeforeBuild, false, routeFingerprint, nowMs);
    }

    /**
     * Evaluates the 2-step Shift+RMB build confirmation state machine.
     * Bypasses client confirmation when {@code confirmBeforeBuild} is false or when another build task is already
     * active (the server's dedicated 5-second two-step override prompt handles active-build cancellation directly).
     * Returns true when construction should proceed immediately; returns false on the first press
     * while arming the 3-second confirmation window.
     */
    public static boolean consumeOrArmBuildConfirm(
            boolean confirmBeforeBuild,
            boolean hasActiveBuild,
            int routeFingerprint,
            long nowMs
    ) {
        if (!confirmBeforeBuild || hasActiveBuild) {
            resetPendingBuildConfirm();
            return true;
        }
        if (pendingBuildConfirmExpiryMs > nowMs && pendingBuildConfirmFingerprint == routeFingerprint) {
            resetPendingBuildConfirm();
            return true;
        }
        pendingBuildConfirmFingerprint = routeFingerprint;
        pendingBuildConfirmExpiryMs = nowMs + BUILD_CONFIRM_WINDOW_MS;
        return false;
    }

    /**
     * Evaluates whether client-side Pavelet interactions are permitted for the given gamemode and server mode.
     * Spectators are always blocked; Adventure (!mayBuild) is blocked on server-authoritative servers
     * while remaining allowed in client-only Blueprint Mode for local visual guidance.
     */
    public static boolean canUseClientInteraction(boolean isSpectator, boolean mayBuild, boolean isServerAuthoritative) {
        if (isSpectator) {
            return false;
        }
        return mayBuild || !isServerAuthoritative;
    }

    /**
     * Evaluates whether client-side Pavelet interactions are permitted for the given player.
     */
    public static boolean canUseClientInteraction(Player player) {
        if (player == null) {
            return false;
        }
        return canUseClientInteraction(
                player.isSpectator(),
                player.mayBuild(),
                PaveletServerState.isServerAuthoritative()
        );
    }

    /**
     * Optimistically toggles Pavelet mode locally and shows HUD feedback if the player is eligible.
     */
    public static boolean toggleModeLocal(Player player) {
        if (player != null && !canUseClientInteraction(player)) {
            return false;
        }
        PlayerPaveletData data = getPlayerData(player);
        boolean newEnabled = !data.enabled();
        setPlayerData(player, data.withEnabled(newEnabled));
        resetPendingBuildConfirm();
        if (player != null) {
            PaveletHudOverlay.showModeToggle(player, newEnabled);
        }
        return true;
    }

    /**
     * Pure Blueprint lock/unlock toggle helper. Returns true if lock state changed.
     */
    public static boolean toggleBlueprintStencilLock(int waypointCount) {
        if (PaveletServerState.isStencilLocked()) {
            PaveletServerState.setStencilLocked(false);
            return true;
        }
        if (waypointCount < 2) {
            return false;
        }
        PaveletServerState.setStencilLocked(true);
        return true;
    }

    /**
     * Intercepts attack trigger (Left Click) before swinging or mining to perform Shift + Left Click mode toggle.
     */
    public static boolean onClientPreAttack(Minecraft client, LocalPlayer player, int clickCount) {
        if (player == null || !player.isShiftKeyDown() || !canUseClientInteraction(player)) {
            return false;
        }

        ItemStack held = player.getMainHandItem();
        PlayerPaveletData data = getPlayerData(player);

        if (isBoundTool(held, data)) {
            long now = System.currentTimeMillis();
            if (now - lastToggleTimestamp < TOGGLE_COOLDOWN_MS) {
                return true; // Suppress attack without double-toggling within cooldown window
            }
            lastToggleTimestamp = now;

            if (toggleModeLocal(player) && ClientPlayNetworking.canSend(ToggleModePayload.TYPE)) {
                ClientPlayNetworking.send(new ToggleModePayload());
            }
            return true; // Cancel vanilla attack action completely
        }

        return false;
    }

    /**
     * Intercepts block attacks (Left Click) to protect blocks from cracking when crouching with a bound tool.
     */
    public static InteractionResult onClientAttackBlock(Player player, Level world, InteractionHand hand, BlockPos pos, Direction direction) {
        if (!world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof LocalPlayer localPlayer)) {
            return InteractionResult.PASS;
        }

        if (!localPlayer.isShiftKeyDown() || !canUseClientInteraction(localPlayer)) {
            return InteractionResult.PASS;
        }

        ItemStack held = localPlayer.getItemInHand(hand);
        PlayerPaveletData data = getPlayerData(localPlayer);

        if (isBoundTool(held, data)) {
            // Return FAIL (consumesAction=false) so Fabric cancels local mining without sending START_DESTROY_BLOCK
            return InteractionResult.FAIL;
        }

        return InteractionResult.PASS;
    }

    /**
     * Intercepts block clicks on the client when Pavelet is active.
     */
    public static InteractionResult onClientUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult) {
        if (!world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof LocalPlayer localPlayer)) {
            return InteractionResult.PASS;
        }

        if (!canUseClientInteraction(localPlayer)) {
            return InteractionResult.PASS;
        }

        ItemStack heldItem = localPlayer.getItemInHand(hand);
        PlayerPaveletData data = getPlayerData(localPlayer);

        if (!isPaveletActive(heldItem, data)) {
            return InteractionResult.PASS;
        }

        BlockPos targetPos = hitResult.getBlockPos();
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        boolean isServerSupported = ClientPlayNetworking.canSend(WaypointActionPayload.TYPE);
        boolean visualOnlyMode = PaveletServerState.isVisualBlueprintOnly(localPlayer);

        if (localPlayer.isShiftKeyDown()) {
            long now = System.currentTimeMillis();
            if (now - lastConfirmTimestamp < CONFIRM_DEBOUNCE_MS) {
                return InteractionResult.FAIL;
            }
            lastConfirmTimestamp = now;

            if (isServerSupported && !visualOnlyMode) {
                if (session.size() < 2) {
                    resetPendingBuildConfirm();
                    PaveletHudOverlay.showErrorMessage(localPlayer,
                            PaveletMessages.error("pavelet.hud.need_two_waypoints_confirm",
                                    "Need at least 2 waypoints to confirm path!"));
                } else {
                    PaveletConfig localCfg = PaveletConfig.getInstance();
                    PaveletConfig effectiveCfg = PaveletServerState.getEffectiveConfig();
                    int effectiveRadius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveCfg.defaultRadius;
                    int routeFingerprint = computeBuildConfirmFingerprint(session.getWaypoints(), data.activePreset(), effectiveRadius);
                    boolean hasActiveBuild = ClientActiveBuildState.getInstance().isActive()
                            || PaveletContextualHud.isBuildInProgress();
                    if (consumeOrArmBuildConfirm(localCfg.confirmBeforeBuild, hasActiveBuild, routeFingerprint, now)) {
                        // Let server validate materials/durability/override before playing confirmation chime & message
                        ClientPlayNetworking.send(WaypointActionPayload.confirm());
                    } else {
                        var activePreset = PathPresetManager.getClientPreset(data.activePreset());
                        String presetName = PaveletHudOverlay.resolvePresetDisplayName(activePreset, data.activePreset());
                        int blockCount = session.getOrComputePlannedStates(world, activePreset, effectiveRadius).size();
                        localPlayer.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 1.1f);
                        Component confirmPrompt = PaveletMessages.warn(
                                "pavelet.hud.confirm_build_prompt",
                                "Confirm build? %s again within 3s %s",
                                PaveletMessages.body("pavelet.input.shift_rmb", "Shift+RMB", ChatFormatting.WHITE),
                                PaveletMessages.body("pavelet.hud.confirm_build_detail", "(%s blocks, %s)",
                                        ChatFormatting.GRAY, blockCount, presetName));
                        if (PaveletHudOverlay.isActionBarFeedbackEnabled()) {
                            PaveletHudOverlay.showActionBar(localPlayer, confirmPrompt);
                        } else {
                            localPlayer.sendSystemMessage(confirmPrompt);
                        }
                    }
                }
            } else {
                // Visual Blueprint Mode (non-Pavelet server or server with allowSurvivalAutoBuild=false):
                // Shift + RMB toggles Lock <-> Unlock locally without sending auto-place packets
                if (PaveletServerState.isStencilLocked()) {
                    PaveletServerState.setStencilLocked(false);
                    BlueprintProgressTracker.reset();
                    localPlayer.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 1.0f);
                    PaveletHudOverlay.showActionBar(localPlayer, PaveletMessages.blueprint(
                            "pavelet.hud.blueprint_unlocked",
                            "Stencil unlocked! You can edit waypoints again.",
                            ChatFormatting.GREEN));
                } else if (session.size() < 2) {
                    PaveletHudOverlay.showErrorMessage(localPlayer,
                            PaveletMessages.error("pavelet.blueprint.need_two_waypoints_lock",
                                    "Need at least 2 waypoints to lock blueprint stencil!"));
                } else {
                    PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
                    int effectiveRadius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveConfig.defaultRadius;
                    var activePreset = PathPresetManager.getClientPreset(data.activePreset());
                    var planned = session.getOrComputePlannedStates(world, activePreset, effectiveRadius);
                    var snapshot = BlueprintProgressTracker.evaluateProgress(
                            planned, world::hasChunkAt, world::getBlockState);
                    if (planned.isEmpty() || snapshot.isFullyBuilt()) {
                        PaveletHudOverlay.showActionBar(localPlayer, PaveletMessages.blueprint(
                                "pavelet.blueprint.route_matches_ground",
                                "Route already matches ground; nothing left to build!",
                                ChatFormatting.GREEN));
                    } else {
                        PaveletServerState.setStencilLocked(true);
                        BlueprintProgressTracker.reset();
                        localPlayer.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                        boolean autoPick = PaveletConfig.getInstance().enableBlueprintAutoPick;
                        Component lockMsg = autoPick
                                ? PaveletMessages.blueprint(
                                        "pavelet.hud.blueprint_locked_autopick",
                                        "Stencil LOCKED (Auto-Pick ON)! Build freely or Shift+RMB to unlock.",
                                        ChatFormatting.YELLOW)
                                : PaveletMessages.blueprint(
                                        "pavelet.hud.blueprint_locked",
                                        "Stencil LOCKED (Visual Only)! Build freely or Shift+RMB to unlock.",
                                        ChatFormatting.GREEN);
                        PaveletHudOverlay.showActionBar(localPlayer, lockMsg);
                    }
                }
            }
            ClientCompat.swingHand(localPlayer, hand);
            // Return FAIL (consumesAction=false) so Fabric cancels vanilla shovel flattening WITHOUT sending
            // a duplicate ServerboundUseItemOnPacket (prevents duplicate ADD -> TOO_CLOSE and vanilla grass flattening)
            return InteractionResult.FAIL;
        } else {
            // In visual-only Blueprint Mode while stencil is locked, let normal RMB pass through to vanilla
            if (visualOnlyMode && PaveletServerState.isStencilLocked()) {
                return InteractionResult.PASS;
            }

            // Normal Right-Click: Add waypoint node
            if (!isWithinReach(localPlayer, targetPos)) {
                PaveletHudOverlay.showErrorMessage(localPlayer,
                        PaveletMessages.error("pavelet.hud.waypoint_out_of_reach", "Waypoint out of reach!"));
                return InteractionResult.FAIL;
            }

            ServerWaypointSession.AddWaypointStatus status = validateNextWaypointEffective(session.getWaypoints(), targetPos);
            if (status != ServerWaypointSession.AddWaypointStatus.ADDED) {
                PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
                Component errorMsg = switch (status) {
                    case TOO_CLOSE -> PaveletMessages.error(
                            "pavelet.hud.waypoint_too_close",
                            "Waypoint too close to previous point (< 1.5 blocks)!");
                    case SEGMENT_TOO_LONG -> PaveletMessages.error(
                            "pavelet.hud.waypoint_segment_too_long",
                            "Segment exceeds max segment length (%s blocks)!",
                            effectiveConfig.maxSegmentLength);
                    case TOTAL_LENGTH_EXCEEDED -> PaveletMessages.error(
                            "pavelet.hud.waypoint_total_too_long",
                            "Path exceeds max total length (%s blocks)!",
                            effectiveConfig.maxTotalPathLength);
                    case MAX_WAYPOINTS_REACHED -> PaveletMessages.error(
                            "pavelet.hud.waypoint_max_reached",
                            "Maximum waypoint limit reached (%s)!",
                            ServerWaypointSession.MAX_WAYPOINTS);
                    default -> PaveletMessages.error(
                            "pavelet.hud.waypoint_invalid",
                            "Invalid waypoint position!");
                };
                PaveletHudOverlay.showErrorMessage(localPlayer, errorMsg);
                return InteractionResult.FAIL;
            }

            session.addWaypoint(targetPos);
            resetPendingBuildConfirm();
            if (isServerSupported) {
                ClientPlayNetworking.send(WaypointActionPayload.add(targetPos));
            }
            PaveletHudOverlay.showWaypointAdded(localPlayer, targetPos, session.size());
            ClientCompat.swingHand(localPlayer, hand);
        }

        // Return FAIL (consumesAction=false) so Minecraft stops startUseItem() without sending ServerboundUseItemOnPacket
        return InteractionResult.FAIL;
    }

    /**
     * Intercepts item use in air (for Shift + RMB Undo).
     */
    public static InteractionResult onClientUseItem(Player player, Level world, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof LocalPlayer localPlayer)) {
            return InteractionResult.PASS;
        }

        if (!canUseClientInteraction(localPlayer)) {
            return InteractionResult.PASS;
        }

        PlayerPaveletData data = getPlayerData(localPlayer);
        if (!isPaveletActive(stack, data)) {
            return InteractionResult.PASS;
        }

        if (localPlayer.isShiftKeyDown()) {
            // While Blueprint stencil is locked, freeze waypoint edits until unlocked
            if (PaveletServerState.isVisualBlueprintOnly(localPlayer) && PaveletServerState.isStencilLocked()) {
                return InteractionResult.PASS;
            }
            ClientWaypointSession session = ClientWaypointSession.getInstance();
            var undone = session.undoWaypoint();
            resetPendingBuildConfirm();
            if (undone.isPresent()) {
                if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
                    ClientPlayNetworking.send(WaypointActionPayload.undo());
                }
                PaveletHudOverlay.showWaypointUndo(localPlayer, undone.get(), session.size());
                return InteractionResult.CONSUME;
            }
        }

        return InteractionResult.PASS;
    }

    /**
     * Validates the next candidate waypoint against effective server/local length limits.
     */
    public static ServerWaypointSession.AddWaypointStatus validateNextWaypointEffective(List<BlockPos> currentWaypoints, BlockPos candidatePos) {
        if (candidatePos == null) {
            return ServerWaypointSession.AddWaypointStatus.INVALID_POSITION;
        }
        int currentSize = currentWaypoints != null ? currentWaypoints.size() : 0;
        if (currentSize >= ServerWaypointSession.MAX_WAYPOINTS) {
            return ServerWaypointSession.AddWaypointStatus.MAX_WAYPOINTS_REACHED;
        }
        if (currentSize > 0) {
            BlockPos last = currentWaypoints.get(currentSize - 1);
            double distSq = candidatePos.distSqr(last);
            if (distSq < ServerWaypointSession.MIN_DISTANCE_SQUARED) {
                return ServerWaypointSession.AddWaypointStatus.TOO_CLOSE;
            }
            PaveletConfig config = PaveletServerState.getEffectiveConfig();
            double segDist = Math.sqrt(distSq);
            if (segDist > config.maxSegmentLength) {
                return ServerWaypointSession.AddWaypointStatus.SEGMENT_TOO_LONG;
            }
            double totalAfter = ServerWaypointSession.computeTotalPathLength(currentWaypoints) + segDist;
            if (totalAfter > config.maxTotalPathLength) {
                return ServerWaypointSession.AddWaypointStatus.TOTAL_LENGTH_EXCEEDED;
            }
        }
        return ServerWaypointSession.AddWaypointStatus.ADDED;
    }

    public static boolean isValidNextWaypoint(ClientWaypointSession session, BlockPos newPos) {
        if (session == null || newPos == null) {
            return false;
        }
        return validateNextWaypointEffective(session.getWaypoints(), newPos)
                == ServerWaypointSession.AddWaypointStatus.ADDED;
    }

    /**
     * Matches server reach tolerance (+0.75 blocks) to account for block-face raycast vs block-center distance.
     */
    public static double getClientReachDistance(Player player) {
        return player == null ? 5.5 : player.blockInteractionRange() + 0.75;
    }

    public static boolean isWithinReach(Player player, BlockPos targetPos) {
        if (player == null || targetPos == null) {
            return false;
        }
        double reach = getClientReachDistance(player);
        Vec3 eyePos = player.getEyePosition();
        Vec3 targetCenter = Vec3.atCenterOf(targetPos);
        return eyePos.distanceToSqr(targetCenter) <= (reach * reach);
    }

    public static boolean isPaveletActive(ItemStack heldItem, PlayerPaveletData data) {
        if (data == null || !data.enabled() || heldItem == null || heldItem.isEmpty()) {
            return false;
        }
        return isBoundTool(heldItem, data);
    }

    private static PlayerPaveletData clientPlayerData = PlayerPaveletData.createDefault();

    public static void resetClientData() {
        clientPlayerData = PlayerPaveletData.createDefault();
        resetPendingBuildConfirm();
    }

    public static void refreshFromConfig() {
        PlayerPaveletData current = clientPlayerData;
        Identifier configuredTool = PlayerPaveletData.getDefaultBoundTool();
        int configuredRadius = PaveletConfig.getInstance().defaultRadius;
        clientPlayerData = current.withBoundTool(configuredTool).withRadius(configuredRadius);
    }

    public static boolean isBoundTool(ItemStack heldItem, PlayerPaveletData data) {
        if (heldItem == null || heldItem.isEmpty()) {
            return false;
        }
        Identifier bound = (data != null && data.boundTool() != null)
                ? data.boundTool()
                : PlayerPaveletData.getDefaultBoundTool();
        Identifier heldId = BuiltInRegistries.ITEM.getKey(heldItem.getItem());
        return heldId.equals(bound);
    }

    public static PlayerPaveletData getPlayerData(Player player) {
        if (player instanceof LocalPlayer || player == null) {
            return clientPlayerData;
        }
        if (PlayerPaveletData.ATTACHMENT == null) {
            return clientPlayerData;
        }
        return player.getAttachedOrElse(PlayerPaveletData.ATTACHMENT, clientPlayerData);
    }

    public static void setPlayerData(Player player, PlayerPaveletData data) {
        if (data != null) {
            clientPlayerData = data;
            if (player != null && PlayerPaveletData.ATTACHMENT != null) {
                player.setAttached(PlayerPaveletData.ATTACHMENT, data);
            }
        }
    }
}
