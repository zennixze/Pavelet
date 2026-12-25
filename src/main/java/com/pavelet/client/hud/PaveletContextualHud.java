package com.pavelet.client.hud;

import com.pavelet.client.interaction.BlueprintAutoPickHandler;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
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
    private static String lastSentHudMessage = "";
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
    private static String cachedMaterialStatus = "";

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
            client.gui.hud.setOverlayMessage(message, false);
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
        lastSentHudMessage = "";
        lastSentComponent = null;
        lastSentHudTime = 0L;
        lastWaypointCount = -1;
        lastRadius = -1;
        lastPresetId = null;
        lastPresetHash = 0;
        lastRuleFingerprint = 0;
        lastCostCalcTime = 0L;
        cachedMaterialStatus = "";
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

    public static String formatProgressBar(int placed, int total) {
        int percentage = (int) Math.min(100, Math.round(((double) placed / Math.max(1, total)) * 100));
        int barLength = 10;
        int filled = Math.min(barLength, (int) Math.round(((double) placed / Math.max(1, total)) * barLength));
        String bar = "█".repeat(filled) + "░".repeat(Math.max(0, barLength - filled));
        return String.format("§6[Pavelet] §aBuilding: §f[%s] %d%% §7(%d/%d blocks)", bar, percentage, placed, total);
    }

    public static String formatHudTag(boolean isBlueprint, boolean stencilLocked, boolean autoPickEnabled) {
        if (!isBlueprint) {
            return "§6[Pavelet]";
        }
        if (stencilLocked) {
            return autoPickEnabled
                    ? "§6[Pavelet Blueprint §eLOCKED • Auto-Pick§6]"
                    : "§6[Pavelet Blueprint §aLOCKED • Visual Only§6]";
        }
        return "§6[Pavelet Blueprint]";
    }

    /**
     * Formats a zero-packet manual placement hint for the targeted unbuilt block,
     * showing its hotbar slot number (1-9), whether a shovel should be used for dirt_path,
     * or whether the required item is in main inventory or missing.
     */
    public static String formatTargetBlockHint(
            Container inventory,
            BlockState currentState,
            BlockState targetState
    ) {
        if (targetState == null || targetState.isAir()) {
            return "";
        }
        String blockName = resolveBlockDisplayName(targetState);
        if (inventory == null) {
            return "§bTarget: " + blockName;
        }

        boolean isDirtPathConvert = targetState.is(Blocks.DIRT_PATH)
                && currentState != null
                && InventoryValidator.isConvertibleToDirtPath(currentState);

        int hotbarSlot = BlueprintAutoPickHandler.resolveHotbarSlotForTarget(inventory, currentState, targetState);
        if (hotbarSlot >= 0) {
            int displaySlot = hotbarSlot + 1;
            if (isDirtPathConvert) {
                return String.format("§bTarget: %s §a(Shovel • Slot %d)", blockName, displaySlot);
            }
            if (targetState.is(Blocks.DIRT_PATH) && inventory.getItem(hotbarSlot).is(Items.DIRT)) {
                return String.format("§bTarget: %s §a(Dirt • Slot %d)", blockName, displaySlot);
            }
            return String.format("§bTarget: %s §a(Slot %d)", blockName, displaySlot);
        }

        if (isDirtPathConvert) {
            boolean hasShovel = ToolRequirementResolver.findMatchingTool(inventory, ItemTags.SHOVELS) >= 0;
            return hasShovel
                    ? String.format("§bTarget: %s §e(Shovel in Inv)", blockName)
                    : String.format("§bTarget: %s §c(Need Shovel)", blockName);
        }

        if (targetState.is(Blocks.DIRT_PATH)) {
            if (InventoryValidator.countItem(inventory, Items.DIRT_PATH) > 0) {
                return String.format("§bTarget: %s §e(In Inv)", blockName);
            }
            if (InventoryValidator.countItem(inventory, Items.DIRT) > 0) {
                return String.format("§bTarget: %s §e(Dirt in Inv)", blockName);
            }
            return String.format("§bTarget: %s §c(Need Dirt)", blockName);
        }

        Item needed = InventoryValidator.getRequiredItem(currentState, targetState);
        if (needed != null && needed != Items.AIR) {
            int count = InventoryValidator.countItem(inventory, needed);
            if (count > 0) {
                return String.format("§bTarget: %s §e(In Inv)", blockName);
            }
            return String.format("§bTarget: %s §c(Missing)", blockName);
        }
        return "§bTarget: " + blockName;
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
            if (!lastSentHudMessage.isEmpty()) reset();
            BlueprintProgressTracker.reset();
            return;
        }

        // Always evaluate locked Visual Blueprint completion before HUD/toast early returns
        BlueprintProgressTracker.ProgressSnapshot lockedProgress = BlueprintProgressTracker.tickAndEvaluate(client);

        if (PaveletHudOverlay.isTemporaryNotificationActive()) return;

        if (isBuildInProgress()) {
            String hudMessage = formatProgressBar(activeBuildPlaced, activeBuildTotal);
            long now = System.currentTimeMillis();
            boolean contentChanged = !hudMessage.equals(lastSentHudMessage);
            if (contentChanged || (now - lastSentHudTime > 1500)) {
                lastSentHudMessage = hudMessage;
                lastSentHudTime = now;
                if (contentChanged || lastSentComponent == null) {
                    lastSentComponent = Component.literal(hudMessage);
                }
                sendInternalOverlay(client, lastSentComponent);
            }
            return;
        }

        PaveletConfig config = PaveletConfig.getInstance();
        if (!config.showContextualHud) return;

        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(client.player);
        if (data == null || !data.enabled()) {
            if (!lastSentHudMessage.isEmpty()) reset();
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
            if (!lastSentHudMessage.isEmpty()) reset();
            return;
        }

        boolean isCreative = client.player.isCreative() || client.player.getAbilities().instabuild;
        PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
        int radius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveConfig.defaultRadius;

        String presetName = PaveletHudOverlay.resolvePresetDisplayName(preset, data.activePreset());
        String materialStatus = getMaterialStatusText(client, data, radius, preset, isCreative, effectiveConfig, isVisualBlueprint, stencilLocked, config.confirmBeforeBuild);
        if (stencilLocked && lockedProgress != null && lockedProgress.totalBlocks() > 0) {
            String progressText = BlueprintProgressTracker.formatLockedProgress(lockedProgress);
            if (isCreative || !materialStatus.contains("Need:")) {
                materialStatus = progressText;
            } else {
                materialStatus = progressText + " §7| " + materialStatus;
            }
        }

        String tag = formatHudTag(isVisualBlueprint, stencilLocked, config.enableBlueprintAutoPick);

        String hudMessage = String.format("%s §e(R:%d) §7| §f%s §7| %s", tag, radius, presetName, materialStatus);

        if (client.hitResult instanceof net.minecraft.world.phys.BlockHitResult blockHit
                && blockHit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && session.size() >= 2) {
            var planned = session.getOrComputePlannedStates(client.level, preset, radius);
            net.minecraft.core.BlockPos targetPos = BlueprintAutoPickHandler.resolvePlannedTargetPos(client.level, planned, blockHit);
            if (targetPos != null && ClientInteractionHandler.isWithinReach(client.player, targetPos)) {
                var targetState = planned.get(targetPos);
                if (targetState != null) {
                    var currentState = client.level.getBlockState(targetPos);
                    if (!BlueprintProgressTracker.isBlockMatchingTarget(currentState, targetState)) {
                        String targetHint = formatTargetBlockHint(
                                isCreative ? null : client.player.getInventory(),
                                currentState,
                                targetState
                        );
                        hudMessage = String.format("%s §e(R:%d) §7| §f%s §7| %s",
                                tag, radius, presetName, targetHint);
                    }
                }
            }
        }

        long now = System.currentTimeMillis();
        boolean contentChanged = !hudMessage.equals(lastSentHudMessage);
        if (contentChanged || (now - lastSentHudTime > 1500)) {
            lastSentHudMessage = hudMessage;
            lastSentHudTime = now;
            if (contentChanged || lastSentComponent == null) {
                lastSentComponent = Component.literal(hudMessage);
            }
            sendInternalOverlay(client, lastSentComponent);
        }
    }

    /**
     * Formats concise contextual onboarding hints for 0 or 1 placed waypoints so new players discover controls
     * without overflowing the Action Bar at GUI Scale 3.
     */
    public static String formatPlottingOnboardingHint(int waypointCount, boolean isCreative) {
        if (waypointCount <= 0) {
            return Component.translatableWithFallback(
                    "pavelet.hud.hint_plot_start",
                    "§7RMB: §fAdd Point §7• §fShift+Scroll§7: Preset"
            ).getString();
        }
        String prefix = isCreative ? "§b✨ Creative §7• " : "";
        return prefix + Component.translatableWithFallback(
                "pavelet.hud.hint_plot_more",
                "§7Waypoints: §e1 §7(RMB: Add 1+ more)"
        ).getString();
    }

    /**
     * Formats the final action hint appended when a route (>= 2 waypoints) is ready to build or lock.
     */
    public static String formatReadyActionHint(boolean isVisualBlueprint, boolean stencilLocked, boolean confirmBeforeBuild) {
        if (stencilLocked) {
            return "";
        }
        if (isVisualBlueprint) {
            return Component.translatableWithFallback("pavelet.hud.hint_lock", " §7• §fShift+RMB§7: Lock").getString();
        }
        return confirmBeforeBuild
                ? Component.translatableWithFallback("pavelet.hud.hint_build_2x", " §7• §f2x Shift+RMB§7: Build").getString()
                : Component.translatableWithFallback("pavelet.hud.hint_build", " §7• §fShift+RMB§7: Build").getString();
    }

    private static String getMaterialStatusText(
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
            return formatPlottingOnboardingHint(waypointCount, isCreative);
        }

        if (isCreative) {
            return "§b✨ Creative Mode" + formatReadyActionHint(isVisualBlueprint, stencilLocked, confirmBeforeBuild);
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

        // Memoized check: reuse cached string if state, preset content, and rules are unchanged and < 500ms has elapsed
        if (waypointCount == lastWaypointCount
                && radius == lastRadius
                && Objects.equals(presetId, lastPresetId)
                && presetHash == lastPresetHash
                && ruleFingerprint == lastRuleFingerprint
                && isCreative == lastCreative
                && (now - lastCostCalcTime < 500)
                && !cachedMaterialStatus.isEmpty()) {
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
        String baseSummary = formatWaypointSummary(summary);
        if (summary != null && summary.totalBlocks() > 0 && summary.isSufficient()) {
            cachedMaterialStatus = baseSummary + formatReadyActionHint(isVisualBlueprint, stencilLocked, confirmBeforeBuild);
        } else {
            cachedMaterialStatus = baseSummary;
        }
        return cachedMaterialStatus;
    }

    public static String formatWaypointSummary(MaterialCostEstimator.CostSummary summary) {
        if (summary == null || summary.totalBlocks() == 0) return "§a✔ Route Matches Ground";
        if (summary.isSufficient()) {
            return String.format("§a✔ Route: %d blocks (Ready)", summary.totalBlocks());
        }
        StringBuilder sb = new StringBuilder("§c✖ Need: ");
        List<String> deficitList = new ArrayList<>();

        if (summary.missing() != null) {
            for (Map.Entry<Item, Integer> entry : summary.missing().entrySet()) {
                String itemName = new ItemStack(entry.getKey()).getHoverName().getString();
                deficitList.add("§e" + itemName + " §cx" + entry.getValue());
            }
        }

        if (summary.toolCosts() != null) {
            for (var toolEntry : summary.toolCosts().values()) {
                if (!toolEntry.isSufficient()) {
                    String typeName = toolEntry.toolType().substring(0, 1).toUpperCase() + toolEntry.toolType().substring(1);
                    deficitList.add("§e" + typeName + " §c" + toolEntry.deficit() + " dur");
                }
            }
        }

        if (deficitList.isEmpty()) {
            return String.format("§a✔ Route: %d blocks (Ready)", summary.totalBlocks());
        }

        int count = 0;
        for (String deficitStr : deficitList) {
            if (count > 0) sb.append(", ");
            sb.append(deficitStr);
            count++;
            if (count >= 2 && deficitList.size() > 2) {
                sb.append(String.format(" §7(+%d more)", deficitList.size() - 2));
                break;
            }
        }
        return sb.toString();
    }

    public static boolean isHoldingBlueprintMaterial(ItemStack held, PathPreset preset) {
        return BlueprintAutoPickHandler.isEligibleBlueprintMaterial(held, preset);
    }
}
