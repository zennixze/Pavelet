package com.pavelet.client.hud;

import com.pavelet.client.interaction.BlueprintAutoPickHandler;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Manages the contextual in-game HUD overlay for Pavelet.
 * Renders real-time preset, radius, and live survival material cost previews
 * directly on the Action Bar overlay when holding an active Pavelet path tool.
 * Employs component memoization and cost throttling to minimize GC allocations per frame.
 */
public final class PaveletContextualHud {

    private static boolean registered = false;
    private static volatile boolean internalHudUpdate = false;
    private static String lastSentHudKey = "";
    private static Component lastSentComponent = null;
    private static long lastSentHudTime = 0L;

    // Memoized cost summary state
    private static int lastWaypointCount = -1;
    private static int lastRadius = -1;
    private static Identifier lastPresetId = null;
    private static int lastPresetHash = 0;
    private static int lastRuleFingerprint = 0;
    private static boolean lastCreative = false;
    private static long lastCostCalcTime = 0L;
    private static Component cachedMaterialStatus = Component.empty();
    private static boolean cachedHasDeficit = false;

    // Live build progress state
    private static int activeBuildPlaced = -1;
    private static int activeBuildTotal = -1;
    private static long buildProgressExpiry = 0L;

    private PaveletContextualHud() {}

    public static boolean isInternalHudUpdate() {
        return internalHudUpdate;
    }

    private static void sendInternalOverlay(Minecraft client, Component message) {
        internalHudUpdate = true;
        try {
            ClientCompat.setOverlayMessage(client, message, false);
        } finally {
            internalHudUpdate = false;
        }
    }

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ClientTickEvents.END_CLIENT_TICK.register(PaveletContextualHud::onClientTick);
    }

    public static void reset() {
        lastSentHudKey = "";
        lastSentComponent = null;
        lastSentHudTime = 0L;
        lastWaypointCount = -1;
        lastRadius = -1;
        lastPresetId = null;
        lastPresetHash = 0;
        lastRuleFingerprint = 0;
        lastCostCalcTime = 0L;
        cachedMaterialStatus = Component.empty();
        cachedHasDeficit = false;
        activeBuildPlaced = -1;
        activeBuildTotal = -1;
        buildProgressExpiry = 0L;
        BlueprintProgressTracker.reset();
    }

    public static void updateBuildProgress(int placed, int total, boolean complete, boolean cancelled) {
        if (complete || cancelled) {
            activeBuildPlaced = -1;
            activeBuildTotal = -1;
            buildProgressExpiry = 0L;
        } else {
            activeBuildPlaced = placed;
            activeBuildTotal = total;
            buildProgressExpiry = System.currentTimeMillis() + 3000L;
        }
    }

    public static boolean isBuildInProgress() {
        return activeBuildTotal > 0 && System.currentTimeMillis() < buildProgressExpiry;
    }

    public static Component formatProgressBar(int placed, int total) {
        int percentage = (int) Math.min(100, Math.round(((double) placed / Math.max(1, total)) * 100));
        int barLength = 10;
        int filled = Math.min(barLength, (int) Math.round(((double) placed / Math.max(1, total)) * barLength));
        String bar = "█".repeat(filled) + "░".repeat(Math.max(0, barLength - filled));
        return PaveletMessages.styled("[Pavelet] ", ChatFormatting.GOLD)
                .append(PaveletMessages.body(
                        "pavelet.hud.building_label", "Building: ", ChatFormatting.GREEN))
                .append(PaveletMessages.styled("[" + bar + "] " + percentage + "% ", ChatFormatting.WHITE))
                .append(PaveletMessages.body(
                        "pavelet.hud.building_blocks", "(%s/%s blocks)", ChatFormatting.GRAY, placed, total));
    }

    public static Component formatHudTag(boolean isBlueprint, boolean stencilLocked, boolean autoPickEnabled) {
        if (!isBlueprint) {
            return PaveletMessages.styled("[Pavelet]", ChatFormatting.GOLD);
        }
        if (stencilLocked) {
            MutableComponent prefix = PaveletMessages.styled("[Pavelet Blueprint ", ChatFormatting.GOLD);
            Component status = autoPickEnabled
                    ? PaveletMessages.body("pavelet.hud.tag_locked_autopick", "LOCKED • Auto-Pick", ChatFormatting.YELLOW)
                    : PaveletMessages.body("pavelet.hud.tag_locked_visual", "LOCKED • Visual Only", ChatFormatting.GREEN);
            return prefix.append(status).append(PaveletMessages.styled("]", ChatFormatting.GOLD));
        }
        return PaveletMessages.styled("[Pavelet Blueprint]", ChatFormatting.GOLD);
    }

    /**
     * Formats a zero-packet manual placement hint for the targeted unbuilt block,
     * showing its hotbar slot number (1-9), whether a shovel should be used for dirt_path,
     * or whether the required item is in main inventory or missing.
     */
    public static Component formatTargetBlockHint(
            Container inventory,
            BlockState currentState,
            BlockState targetState
    ) {
        if (targetState == null || targetState.isAir()) {
            return Component.empty();
        }
        String blockName = resolveBlockDisplayName(targetState);
        MutableComponent targetLabel = PaveletMessages.body(
                "pavelet.hud.target_label", "Target: %s", ChatFormatting.AQUA, blockName);
        if (inventory == null) {
            return targetLabel;
        }

        boolean isDirtPathConvert = targetState.is(Blocks.DIRT_PATH)
                && currentState != null
                && InventoryValidator.isConvertibleToDirtPath(currentState);

        int hotbarSlot = BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inventory, currentState, targetState);
        if (hotbarSlot >= 0) {
            int displaySlot = hotbarSlot + 1;
            if (isDirtPathConvert) {
                return targetLabel.append(" ")
                        .append(PaveletMessages.body("pavelet.hud.target_shovel_slot", "(Shovel • Slot %s)", ChatFormatting.GREEN, displaySlot));
            }
            if (targetState.is(Blocks.DIRT_PATH) && inventory.getItem(hotbarSlot).is(Items.DIRT)) {
                return targetLabel.append(" ")
                        .append(PaveletMessages.body("pavelet.hud.target_dirt_slot", "(Dirt • Slot %s)", ChatFormatting.GREEN, displaySlot));
            }
            return targetLabel.append(" ")
                    .append(PaveletMessages.body("pavelet.hud.target_slot", "(Slot %s)", ChatFormatting.GREEN, displaySlot));
        }

        if (isDirtPathConvert) {
            boolean hasShovel = ToolRequirementResolver.findMatchingTool(inventory, ItemTags.SHOVELS) >= 0;
            return targetLabel.append(" ").append(hasShovel
                    ? PaveletMessages.body("pavelet.hud.target_shovel_inv", "(Shovel in Inv)", ChatFormatting.YELLOW)
                    : PaveletMessages.body("pavelet.hud.target_need_shovel", "(Need Shovel)", ChatFormatting.RED));
        }

        if (targetState.is(Blocks.DIRT_PATH)) {
            if (InventoryValidator.countItem(inventory, Items.DIRT_PATH) > 0) {
                return targetLabel.append(" ")
                        .append(PaveletMessages.body("pavelet.hud.target_in_inv", "(In Inv)", ChatFormatting.YELLOW));
            }
            if (InventoryValidator.countItem(inventory, Items.DIRT) > 0) {
                return targetLabel.append(" ")
                        .append(PaveletMessages.body("pavelet.hud.target_dirt_inv", "(Dirt in Inv)", ChatFormatting.YELLOW));
            }
            return targetLabel.append(" ")
                    .append(PaveletMessages.body("pavelet.hud.target_need_dirt", "(Need Dirt)", ChatFormatting.RED));
        }

        Item needed = InventoryValidator.getRequiredItem(currentState, targetState);
        if (needed != null && needed != Items.AIR) {
            int count = InventoryValidator.countItem(inventory, needed);
            return targetLabel.append(" ").append(count > 0
                    ? PaveletMessages.body("pavelet.hud.target_in_inv", "(In Inv)", ChatFormatting.YELLOW)
                    : PaveletMessages.body("pavelet.hud.target_missing", "(Missing)", ChatFormatting.RED));
        }
        return targetLabel;
    }

    private static String resolveBlockDisplayName(BlockState targetState) {
        String translated = targetState.getBlock().getName().getString();
        if (translated != null && !translated.isBlank()
                && !translated.startsWith("block.") && !translated.startsWith("item.")) {
            return translated;
        }
        if (targetState.is(Blocks.DIRT_PATH)) {
            return "Dirt Path";
        }
        Item asItem = targetState.getBlock().asItem();
        if (asItem != null && asItem != Items.AIR) {
            return ServerFeedbackFormatter.formatItemName(asItem);
        }
        return translated != null ? translated : "Block";
    }

    public static void onClientTick(Minecraft client) {
        if (client.player == null || client.level == null) return;
        if (!ClientInteractionHandler.canUseClientInteraction(client.player)) {
            if (!lastSentHudKey.isEmpty()) reset();
            BlueprintProgressTracker.reset();
            return;
        }

        // Always evaluate locked Visual Blueprint completion before HUD/toast early returns
        BlueprintProgressTracker.ProgressSnapshot lockedProgress = BlueprintProgressTracker.tickAndEvaluate(client);

        if (PaveletHudOverlay.isTemporaryNotificationActive()) return;

        if (isBuildInProgress()) {
            Component bar = formatProgressBar(activeBuildPlaced, activeBuildTotal);
            dispatchOverlayIfChanged(client, bar);
            return;
        }

        PaveletConfig config = PaveletConfig.getInstance();
        if (!config.showContextualHud) return;

        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        if (data == null || !data.enabled()) {
            if (!lastSentHudKey.isEmpty()) reset();
            return;
        }

        ItemStack held = client.player.getMainHandItem();
        boolean holdingTool = ClientInteractionHandler.isPaveletActive(held, data);
        boolean isVisualBlueprint = PaveletServerState.isVisualBlueprintOnly(client.player);
        boolean stencilLocked = isVisualBlueprint && PaveletServerState.isStencilLocked();
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        boolean hasActiveWaypoints = session.size() >= 2;
        PathPreset preset = PathPresetManager.getClientPreset(data.activePreset());
        boolean holdingBlueprintMaterial = hasActiveWaypoints && isHoldingBlueprintMaterial(held, preset);

        if (!holdingTool && !stencilLocked && !holdingBlueprintMaterial) {
            if (!lastSentHudKey.isEmpty()) reset();
            return;
        }

        boolean isCreative = client.player.isCreative() || client.player.getAbilities().instabuild;
        PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
        int radius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveConfig.defaultRadius;

        String presetName = PaveletHudOverlay.resolvePresetDisplayName(preset, data.activePreset());
        Component materialStatus = getMaterialStatusComponent(
                client, data, radius, preset, isCreative, effectiveConfig,
                isVisualBlueprint, stencilLocked, config.confirmBeforeBuild);
        if (stencilLocked && lockedProgress != null && lockedProgress.totalBlocks() > 0) {
            MutableComponent progressComp = BlueprintProgressTracker.formatLockedProgress(lockedProgress);
            materialStatus = (isCreative || !cachedHasDeficit)
                    ? progressComp
                    : progressComp.append(PaveletMessages.styled(" | ", ChatFormatting.GRAY)).append(materialStatus);
        }

        Component tag = formatHudTag(isVisualBlueprint, stencilLocked, config.enableBlueprintAutoPick);
        Component payloadStatus = materialStatus;

        if (client.hitResult instanceof BlockHitResult blockHit
                && blockHit.getType() == HitResult.Type.BLOCK
                && session.size() >= 2) {
            var planned = session.getOrComputePlannedStates(client.level, preset, radius);
            BlockPos targetPos = BlueprintAutoPickHandler.resolvePlannedTargetPos(client.level, planned, blockHit);
            if (targetPos != null && ClientInteractionHandler.isWithinReach(client.player, targetPos)) {
                var targetState = planned.get(targetPos);
                if (targetState != null) {
                    var currentState = client.level.getBlockState(targetPos);
                    if (!BlueprintProgressTracker.isBlockMatchingTarget(currentState, targetState)) {
                        payloadStatus = formatTargetBlockHint(
                                isCreative ? null : client.player.getInventory(),
                                currentState,
                                targetState
                        );
                    }
                }
            }
        }

        Component hudMessage = tag.copy()
                .append(PaveletMessages.styled(" (R:" + radius + ")", ChatFormatting.YELLOW))
                .append(PaveletMessages.styled(" | ", ChatFormatting.GRAY))
                .append(PaveletMessages.styled(presetName, ChatFormatting.WHITE))
                .append(PaveletMessages.styled(" | ", ChatFormatting.GRAY))
                .append(payloadStatus);
        dispatchOverlayIfChanged(client, hudMessage);
    }

    private static void dispatchOverlayIfChanged(Minecraft client, Component message) {
        String key = message.getString();
        long now = System.currentTimeMillis();
        boolean contentChanged = !key.equals(lastSentHudKey);
        if (contentChanged || (now - lastSentHudTime > 1500)) {
            lastSentHudKey = key;
            lastSentHudTime = now;
            if (contentChanged || lastSentComponent == null) {
                lastSentComponent = message;
            }
            sendInternalOverlay(client, lastSentComponent);
        }
    }

    /**
     * Formats concise contextual onboarding hints for 0 or 1 placed waypoints so new players discover controls
     * without overflowing the Action Bar at GUI Scale 3.
     */
    public static Component formatPlottingOnboardingHint(int waypointCount, boolean isCreative) {
        if (waypointCount <= 0) {
            return PaveletMessages.body(
                    "pavelet.hud.hint_plot_start",
                    "%s: %s • %s: Preset",
                    ChatFormatting.GRAY,
                    PaveletMessages.body("pavelet.input.rmb", "RMB", ChatFormatting.GRAY),
                    PaveletMessages.body("pavelet.hud.action_add_point", "Add Point", ChatFormatting.WHITE),
                    PaveletMessages.styled("Shift+Scroll", ChatFormatting.WHITE));
        }
        MutableComponent comp = Component.empty();
        if (isCreative) {
            comp.append(PaveletMessages.body("pavelet.hud.hint_creative_prefix", "✨ Creative", ChatFormatting.AQUA))
                    .append(PaveletMessages.styled(" • ", ChatFormatting.GRAY));
        }
        return comp.append(PaveletMessages.body(
                "pavelet.hud.hint_plot_more",
                "Waypoints: %s (RMB: Add 1+ more)",
                ChatFormatting.GRAY,
                PaveletMessages.styled("1", ChatFormatting.YELLOW)));
    }

    /**
     * Formats the final action hint appended when a route (>= 2 waypoints) is ready to build or lock.
     */
    public static Component formatReadyActionHint(boolean isVisualBlueprint, boolean stencilLocked, boolean confirmBeforeBuild) {
        if (stencilLocked) {
            return Component.empty();
        }
        if (isVisualBlueprint) {
            return PaveletMessages.styled(" • ", ChatFormatting.GRAY)
                    .append(PaveletMessages.body(
                            "pavelet.hud.hint_lock",
                            "%s: Lock",
                            ChatFormatting.GRAY,
                            PaveletMessages.styled("Shift+RMB", ChatFormatting.WHITE)));
        }
        if (confirmBeforeBuild) {
            return PaveletMessages.styled(" • ", ChatFormatting.GRAY)
                    .append(PaveletMessages.body(
                            "pavelet.hud.hint_build_2x",
                            "%s: Build",
                            ChatFormatting.GRAY,
                            PaveletMessages.styled("2x Shift+RMB", ChatFormatting.WHITE)));
        }
        return PaveletMessages.styled(" • ", ChatFormatting.GRAY)
                .append(PaveletMessages.body(
                        "pavelet.hud.hint_build",
                        "%s: Build",
                        ChatFormatting.GRAY,
                        PaveletMessages.styled("Shift+RMB", ChatFormatting.WHITE)));
    }

    private static Component getMaterialStatusComponent(
            Minecraft client,
            PlayerPaveletData data,
            int radius,
            PathPreset preset,
            boolean isCreative,
            PaveletConfig effectiveConfig,
            boolean isVisualBlueprint,
            boolean stencilLocked,
            boolean confirmBeforeBuild
    ) {
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        int waypointCount = session.size();
        if (waypointCount < 2) {
            cachedHasDeficit = false;
            return formatPlottingOnboardingHint(waypointCount, isCreative);
        }

        if (isCreative) {
            cachedHasDeficit = false;
            return PaveletMessages.body("pavelet.hud.creative_mode", "✨ Creative Mode", ChatFormatting.AQUA)
                    .append(formatReadyActionHint(isVisualBlueprint, stencilLocked, confirmBeforeBuild));
        }

        Identifier presetId = preset != null ? preset.id() : null;
        int presetHash = preset != null ? preset.hashCode() : 0;
        int ruleFingerprint = Objects.hash(
                effectiveConfig.requireMaterialsInSurvival,
                effectiveConfig.consumeToolDurability,
                effectiveConfig.requireCorrectToolType,
                effectiveConfig.protectCoreZone,
                data.boundTool(),
                isVisualBlueprint,
                stencilLocked,
                confirmBeforeBuild
        );
        long now = System.currentTimeMillis();

        // Memoized check: reuse cached component if state, preset content, and rules are unchanged and < 500ms has elapsed
        if (waypointCount == lastWaypointCount
                && radius == lastRadius
                && Objects.equals(presetId, lastPresetId)
                && presetHash == lastPresetHash
                && ruleFingerprint == lastRuleFingerprint
                && isCreative == lastCreative
                && (now - lastCostCalcTime < 500)
                && !cachedMaterialStatus.getString().isEmpty()) {
            return cachedMaterialStatus;
        }

        lastWaypointCount = waypointCount;
        lastRadius = radius;
        lastPresetId = presetId;
        lastPresetHash = presetHash;
        lastRuleFingerprint = ruleFingerprint;
        lastCreative = isCreative;
        lastCostCalcTime = now;

        MaterialCostEstimator.CostSummary summary = MaterialCostEstimator.estimateWaypointCost(
                client.level,
                client.player.getInventory(),
                session.getWaypoints(),
                radius,
                preset,
                false
        );
        Component baseSummary = formatWaypointSummary(summary);
        boolean ready = summary != null && summary.totalBlocks() > 0 && summary.isSufficient();
        cachedHasDeficit = summary != null && !summary.isSufficient();
        if (ready) {
            cachedMaterialStatus = baseSummary.copy()
                    .append(formatReadyActionHint(isVisualBlueprint, stencilLocked, confirmBeforeBuild));
        } else {
            cachedMaterialStatus = baseSummary;
        }
        return cachedMaterialStatus;
    }

    public static Component formatWaypointSummary(MaterialCostEstimator.CostSummary summary) {
        if (summary == null || summary.totalBlocks() == 0) {
            return PaveletMessages.body("pavelet.hud.route_matches_ground", "✔ Route Matches Ground", ChatFormatting.GREEN);
        }
        if (summary.isSufficient()) {
            return PaveletMessages.body("pavelet.hud.route_ready", "✔ Route: %s blocks (Ready)", ChatFormatting.GREEN, summary.totalBlocks());
        }
        List<Component> deficitList = new ArrayList<>();

        if (summary.missing() != null) {
            for (Map.Entry<Item, Integer> entry : summary.missing().entrySet()) {
                String itemName = new ItemStack(entry.getKey()).getHoverName().getString();
                deficitList.add(PaveletMessages.styled(itemName + " ", ChatFormatting.YELLOW)
                        .append(PaveletMessages.styled("x" + entry.getValue(), ChatFormatting.RED)));
            }
        }

        if (summary.toolCosts() != null) {
            for (var toolEntry : summary.toolCosts().values()) {
                if (!toolEntry.isSufficient()) {
                    Component typeComp = ServerFeedbackFormatter.formatLocalizedToolType(toolEntry.toolType());
                    deficitList.add(typeComp.copy().withStyle(ChatFormatting.YELLOW)
                            .append(PaveletMessages.styled(" ", ChatFormatting.YELLOW))
                            .append(PaveletMessages.styled(toolEntry.deficit() + " dur", ChatFormatting.RED)));
                }
            }
        }

        if (deficitList.isEmpty()) {
            return PaveletMessages.body("pavelet.hud.route_ready", "✔ Route: %s blocks (Ready)", ChatFormatting.GREEN, summary.totalBlocks());
        }

        MutableComponent result = PaveletMessages.body("pavelet.hud.need_prefix", "✖ Need: ", ChatFormatting.RED);
        int count = 0;
        for (Component deficitComp : deficitList) {
            if (count > 0) {
                result.append(PaveletMessages.styled(", ", ChatFormatting.RED));
            }
            result.append(deficitComp);
            count++;
            if (count >= 2 && deficitList.size() > 2) {
                result.append(PaveletMessages.body("pavelet.feedback.more_count", " (+%s more)", ChatFormatting.GRAY, deficitList.size() - 2));
                break;
            }
        }
        return result;
    }

    public static boolean isHoldingBlueprintMaterial(ItemStack held, PathPreset preset) {
        return BlueprintAutoPickHandler.isEligibleBlueprintMaterial(held, preset);
    }
}
