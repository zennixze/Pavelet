package com.pavelet.client.session;

import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.render.TexturedGhostBlockRenderer;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Tracks live manual-build progress for locked Visual Blueprint stencils and automatically
 * detects 100% completion on the client (including Vanilla/Paper/Plot servers with zero extra packets).
 *
 * <p>Applies a 3-tick (~150ms) stability debounce and chunk-loaded check before completing so
 * server-reverted placements in protected plots never falsely dismiss the player's blueprint.
 */
public final class BlueprintProgressTracker {

    public static final int REQUIRED_STABLE_COMPLETE_TICKS = 3;

    private static int consecutiveCompleteTicks = 0;

    public record ProgressSnapshot(
            int builtBlocks,
            int totalBlocks,
            boolean allChunksLoaded
    ) {
        public int remainingBlocks() {
            return Math.max(0, totalBlocks - builtBlocks);
        }

        public int percentage() {
            if (totalBlocks <= 0) {
                return 0;
            }
            return (int) Math.min(100, Math.round(((double) builtBlocks / totalBlocks) * 100.0));
        }

        public boolean isFullyBuilt() {
            return allChunksLoaded && totalBlocks > 0 && builtBlocks >= totalBlocks;
        }
    }

    private BlueprintProgressTracker() {}

    public static void reset() {
        consecutiveCompleteTicks = 0;
    }

    public static int getConsecutiveCompleteTicks() {
        return consecutiveCompleteTicks;
    }

    /**
     * Checks whether a live world block state satisfies a planned target block state.
     * Exact state equality always matches; when the target is a block's default state
     * (all standard palette entries), matching the same block type also accepts rotated
     * pillar/axis placements (e.g. basalt/deepslate/log placed against a dug-out hole side wall)
     * or snowy grass variants.
     */
    public static boolean isBlockMatchingTarget(BlockState current, BlockState target) {
        if (current == null || target == null) {
            return false;
        }
        if (current.equals(target)) {
            return true;
        }
        return target.equals(target.getBlock().defaultBlockState()) && current.is(target.getBlock());
    }

    /**
     * Pure progress evaluator comparing planned states against live world states.
     */
    public static ProgressSnapshot evaluateProgress(
            Map<BlockPos, BlockState> plannedStates,
            Predicate<BlockPos> isChunkLoaded,
            Function<BlockPos, BlockState> worldStateLookup
    ) {
        if (plannedStates == null || plannedStates.isEmpty() || worldStateLookup == null) {
            return new ProgressSnapshot(0, 0, true);
        }
        int total = plannedStates.size();
        int built = 0;
        for (Map.Entry<BlockPos, BlockState> entry : plannedStates.entrySet()) {
            BlockPos pos = entry.getKey();
            if (isChunkLoaded != null && !isChunkLoaded.test(pos)) {
                return new ProgressSnapshot(built, total, false);
            }
            BlockState current = worldStateLookup.apply(pos);
            if (isBlockMatchingTarget(current, entry.getValue())) {
                built++;
            }
        }
        return new ProgressSnapshot(built, total, true);
    }

    /**
     * Updates the completion stability debounce counter and returns {@code true} only when
     * the locked stencil has remained 100% built for {@link #REQUIRED_STABLE_COMPLETE_TICKS} ticks.
     */
    public static boolean updateCompletionDebounce(boolean stencilLocked, ProgressSnapshot snapshot) {
        if (!stencilLocked || snapshot == null || !snapshot.isFullyBuilt()) {
            consecutiveCompleteTicks = 0;
            return false;
        }
        consecutiveCompleteTicks++;
        if (consecutiveCompleteTicks >= REQUIRED_STABLE_COMPLETE_TICKS) {
            consecutiveCompleteTicks = 0;
            return true;
        }
        return false;
    }

    /**
     * Formats compact live progress text for a locked Blueprint stencil HUD.
     */
    public static MutableComponent formatLockedProgress(ProgressSnapshot snapshot) {
        if (snapshot == null || snapshot.totalBlocks() <= 0) {
            return PaveletMessages.styled("✔ 0/0", ChatFormatting.GREEN);
        }
        return PaveletMessages.body(
                "pavelet.hud.blueprint_progress",
                "Progress: %s %s",
                ChatFormatting.GREEN,
                PaveletMessages.styled(snapshot.builtBlocks() + "/" + snapshot.totalBlocks(), ChatFormatting.WHITE),
                PaveletMessages.styled("(" + snapshot.percentage() + "%)", ChatFormatting.GRAY));
    }

    /**
     * Evaluates a locked Visual Blueprint stencil on each client tick, triggering auto-completion
     * (unlock, clear waypoints/beacons/rails, sound chime, and localized Action Bar toast)
     * even when the Contextual HUD is disabled or a temporary toast is currently displayed.
     *
     * @return the latest {@link ProgressSnapshot} if a locked blueprint is active and still in progress,
     *         or {@code null} if not in locked blueprint mode or if completion just fired.
     */
    public static ProgressSnapshot tickAndEvaluate(Minecraft client) {
        if (client == null || client.player == null || client.level == null) {
            reset();
            return null;
        }
        if (!ClientInteractionHandler.canUseClientInteraction(client.player)) {
            reset();
            return null;
        }
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        boolean isVisualBlueprint = PaveletServerState.isVisualBlueprintOnly(client.player);
        boolean stencilLocked = isVisualBlueprint && PaveletServerState.isStencilLocked();
        ClientWaypointSession session = ClientWaypointSession.getInstance();

        if (data == null || !data.enabled() || !stencilLocked || session.size() < 2) {
            reset();
            return null;
        }

        PathPreset preset = PathPresetManager.getClientPreset(data.activePreset());
        if (preset == null) {
            reset();
            return null;
        }

        PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
        int radius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveConfig.defaultRadius;
        Map<BlockPos, BlockState> planned = session.getOrComputePlannedStates(client.level, preset, radius);

        ProgressSnapshot snapshot = evaluateProgress(
                planned,
                client.level::hasChunkAt,
                client.level::getBlockState
        );

        if (updateCompletionDebounce(true, snapshot)) {
            completeLockedBlueprint(client, snapshot.totalBlocks());
            return null;
        }
        return snapshot;
    }

    private static void completeLockedBlueprint(Minecraft client, int totalBlocks) {
        ClientWaypointSession.getInstance().clear();
        TexturedGhostBlockRenderer.clear();
        PaveletContextualHud.reset();

        // Sync clear to server only when connected to a Pavelet server (e.g. allowSurvivalAutoBuild=OFF);
        // Vanilla/Paper/Plot servers receive zero extra packets.
        if (ClientPlayNetworking.canSend(WaypointActionPayload.TYPE)) {
            ClientPlayNetworking.send(new WaypointActionPayload(WaypointActionPayload.Action.CLEAR, BlockPos.ZERO));
        }

        PaveletHudOverlay.showActionBar(
                client.player,
                PaveletMessages.blueprint(
                        "pavelet.hud.blueprint_completed",
                        "✔ Blueprint Completed! (%s blocks)",
                        ChatFormatting.GREEN,
                        totalBlocks)
        );
        PaveletHudOverlay.playWaypointConfirmSound(client.player);
    }
}
