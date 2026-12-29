package com.pavelet.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.input.PaveletKeyBindings;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.ClientPresetSyncHelper;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Client-side command handler for /pavelet and /pvl:
 * - Intercepts /pvl menu and /pavelet menu locally via {@link ClientSendMessageEvents#ALLOW_COMMAND}
 *   (and unattended click-event intercept) so the GUI opens in Singleplayer, Pavelet Servers, and Vanilla Servers.
 * - Registers the full zero-packet Blueprint Mode fallback command tree on /pavelet and /pvl gated at the root
 *   by {@code !PaveletServerState.isServerAuthoritative()} so Pavelet server commands never get shadowed by Brigadier
 *   unknown-argument errors.
 */
@Environment(EnvType.CLIENT)
public final class PaveletClientCommand {

    private static boolean registered = false;

    private PaveletClientCommand() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            if (isOpenMenuCommand(command)) {
                PaveletKeyBindings.requestOpenMenu();
                return false;
            }
            return true;
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                registerCommands(dispatcher, () -> !PaveletServerState.isServerAuthoritative()));
    }

    /**
     * Returns true when the raw command string (with or without leading slash) invokes
     * {@code /pvl menu} or {@code /pavelet menu} with no extra arguments.
     */
    public static boolean isOpenMenuCommand(String rawCommand) {
        if (rawCommand == null) {
            return false;
        }
        String trimmed = rawCommand.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return false;
        }
        String[] parts = trimmed.split("\\s+");
        return parts.length == 2
                && ("pvl".equalsIgnoreCase(parts[0]) || "pavelet".equalsIgnoreCase(parts[0]))
                && "menu".equalsIgnoreCase(parts[1]);
    }

    /**
     * Registers client subcommands on both /pavelet and /pvl using an injectable fallback predicate for testability.
     */
    public static void registerCommands(
            CommandDispatcher<FabricClientCommandSource> dispatcher,
            BooleanSupplier isVanillaFallback
    ) {
        dispatcher.register(buildClientRoot("pavelet", isVanillaFallback));
        dispatcher.register(buildClientRoot("pvl", isVanillaFallback));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> buildClientRoot(
            String literal,
            BooleanSupplier isVanillaFallback
    ) {
        return ClientCommands.literal(literal)
                .requires(src -> isVanillaFallback.getAsBoolean())
                .executes(ctx -> executeLocalToggle(ctx.getSource(), null))
                .then(ClientCommands.literal("menu")
                        .executes(ctx -> {
                            PaveletKeyBindings.requestOpenMenu();
                            return 1;
                        }))
                .then(ClientCommands.literal("help")
                        .executes(ctx -> {
                            ctx.getSource().sendFeedback(buildHelpMessage(
                                    PaveletKeyBindings.getOpenMenuKeyLabel(),
                                    isVanillaFallback.getAsBoolean()));
                            return 1;
                        }))
                .then(ClientCommands.literal("toggle")
                        .executes(ctx -> executeLocalToggle(ctx.getSource(), null)))
                .then(ClientCommands.literal("on")
                        .executes(ctx -> executeLocalToggle(ctx.getSource(), Boolean.TRUE)))
                .then(ClientCommands.literal("off")
                        .executes(ctx -> executeLocalToggle(ctx.getSource(), Boolean.FALSE)))
                .then(ClientCommands.literal("clear")
                        .executes(ctx -> executeLocalClear(ctx.getSource())))
                .then(ClientCommands.literal("undo")
                        .executes(ctx -> executeLocalUndo(ctx.getSource()))
                        .then(ClientCommands.literal("waypoint").executes(ctx -> executeLocalUndo(ctx.getSource()))))
                .then(ClientCommands.literal("redo")
                        .executes(ctx -> executeLocalRedo(ctx.getSource()))
                        .then(ClientCommands.literal("waypoint").executes(ctx -> executeLocalRedo(ctx.getSource()))))
                .then(ClientCommands.literal("preset")
                        .then(ClientCommands.argument("preset", IdentifierArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                        PathPresetManager.getAvailablePresetIds(true), builder))
                                .executes(ctx -> executeLocalPreset(ctx.getSource(), ctx.getArgument("preset", Identifier.class)))))
                .then(ClientCommands.literal("radius")
                        .then(ClientCommands.argument("radius", IntegerArgumentType.integer(1, 5))
                                .executes(ctx -> executeLocalRadius(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(ClientCommands.literal("tool")
                        .executes(ctx -> executeLocalToolStatus(ctx.getSource()))
                        .then(ClientCommands.argument("target", IdentifierArgument.id())
                                .suggests((ctx, builder) -> {
                                    SharedSuggestionProvider.suggest(List.of("hand", "reset"), builder);
                                    return SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder);
                                })
                                .executes(PaveletClientCommand::executeLocalToolTarget)))
                .then(ClientCommands.literal("status")
                        .executes(ctx -> executeLocalStatus(ctx.getSource())))
                .then(ClientCommands.literal("config")
                        .executes(ctx -> executeLocalStatus(ctx.getSource())));
    }

    public static Component buildHelpMessage(String menuKeyLabel, boolean isBlueprintMode) {
        return PaveletMessages.buildHelpMessage(menuKeyLabel, isBlueprintMode, true);
    }

    private static boolean requireLocalUsable(FabricClientCommandSource source) {
        var player = source.getPlayer();
        if (player == null || !ClientInteractionHandler.canUseClientInteraction(player)) {
            source.sendError(PaveletMessages.blueprintError(
                    "pavelet.blueprint.disabled_spectator",
                    "This command is disabled in Spectator mode."));
            return false;
        }
        return true;
    }

    private static int executeLocalToggle(FabricClientCommandSource source, Boolean explicitState) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var player = source.getPlayer();
        PlayerPaveletData current = ClientInteractionHandler.getPlayerData(player);
        boolean next = explicitState != null ? explicitState : !current.enabled();
        ClientInteractionHandler.setPlayerData(player, current.withEnabled(next));
        ClientInteractionHandler.resetPendingBuildConfirm();
        PaveletHudOverlay.showModeToggle(player, next);
        source.sendFeedback(next
                ? PaveletMessages.blueprint("pavelet.hud.toggle_on", "Enabled", ChatFormatting.GREEN)
                : PaveletMessages.blueprint("pavelet.hud.toggle_off", "Disabled", ChatFormatting.RED));
        return 1;
    }

    private static int executeLocalClear(FabricClientCommandSource source) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var player = source.getPlayer();
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        int cleared = session.size();
        session.clear();
        PaveletServerState.setStencilLocked(false);
        BlueprintProgressTracker.reset();
        ClientInteractionHandler.resetPendingBuildConfirm();
        if (cleared > 0) {
            PaveletHudOverlay.showActionBar(player, PaveletHudOverlay.getWaypointClearedMessage(cleared));
        }
        source.sendFeedback(PaveletMessages.blueprint(
                "pavelet.blueprint.cleared_waypoints",
                "Cleared %s waypoint(s).",
                ChatFormatting.GRAY,
                PaveletMessages.styled(String.valueOf(cleared), ChatFormatting.YELLOW)));
        return 1;
    }

    private static int executeLocalUndo(FabricClientCommandSource source) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var player = source.getPlayer();
        if (PaveletServerState.isStencilLocked()) {
            source.sendError(PaveletMessages.blueprintWarn(
                    "pavelet.blueprint.stencil_locked_unlock_first",
                    "Stencil is locked. Shift+RMB to unlock first."));
            return 0;
        }
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        var undone = session.undoWaypoint();
        ClientInteractionHandler.resetPendingBuildConfirm();
        if (undone.isEmpty()) {
            source.sendError(PaveletMessages.blueprintWarn(
                    "pavelet.blueprint.no_waypoints_undo",
                    "No waypoints to undo."));
            return 0;
        }
        PaveletHudOverlay.showWaypointUndo(player, undone.get(), session.size());
        return 1;
    }

    private static int executeLocalRedo(FabricClientCommandSource source) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var player = source.getPlayer();
        if (PaveletServerState.isStencilLocked()) {
            source.sendError(PaveletMessages.blueprintWarn(
                    "pavelet.blueprint.stencil_locked_unlock_first",
                    "Stencil is locked. Shift+RMB to unlock first."));
            return 0;
        }
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        var redone = session.redoWaypoint();
        ClientInteractionHandler.resetPendingBuildConfirm();
        if (redone.isEmpty()) {
            source.sendError(PaveletMessages.blueprintWarn(
                    "pavelet.blueprint.no_waypoints_redo",
                    "No undone waypoints to redo."));
            return 0;
        }
        PaveletHudOverlay.showWaypointAdded(player, redone.get(), session.size());
        return 1;
    }

    private static int executeLocalPreset(FabricClientCommandSource source, Identifier presetId) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        if (!PathPresetManager.hasClientPreset(presetId)) {
            source.sendError(PaveletMessages.blueprintError(
                    "pavelet.blueprint.unknown_preset",
                    "Unknown preset: %s", String.valueOf(presetId)));
            return 0;
        }
        Minecraft mc = source.getClient();
        PathPreset preset = PathPresetManager.getClientPreset(presetId);
        String name = PaveletHudOverlay.resolvePresetDisplayName(preset, presetId);
        ClientPresetSyncHelper.selectAndSyncPreset(mc, presetId);
        ClientInteractionHandler.resetPendingBuildConfirm();
        PaveletHudOverlay.showPresetSelected(source.getPlayer(), presetId, name);
        source.sendFeedback(PaveletMessages.blueprint(
                "pavelet.blueprint.preset_set",
                "Preset set to %s",
                ChatFormatting.GRAY,
                PaveletMessages.styled(name, ChatFormatting.YELLOW)));
        return 1;
    }

    private static int executeLocalRadius(FabricClientCommandSource source, int radius) {
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var player = source.getPlayer();
        int clamped = Math.clamp(radius, PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS);
        PlayerPaveletData current = ClientInteractionHandler.getPlayerData(player);
        ClientInteractionHandler.setPlayerData(player, current.withRadius(clamped));
        BlueprintProgressTracker.reset();
        ClientInteractionHandler.resetPendingBuildConfirm();
        PaveletHudOverlay.showRadiusChanged(player, clamped);
        source.sendFeedback(PaveletMessages.blueprint(
                "pavelet.blueprint.radius_set",
                "Radius set to %s",
                ChatFormatting.GRAY,
                PaveletMessages.styled(String.valueOf(clamped), ChatFormatting.YELLOW)));
        return 1;
    }

    private static int executeLocalToolStatus(FabricClientCommandSource source) {
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(source.getPlayer());
        source.sendFeedback(PaveletMessages.blueprint(
                "pavelet.blueprint.bound_tool_status",
                "Bound tool: %s",
                ChatFormatting.GRAY,
                PaveletMessages.styled(data.boundTool().toString(), ChatFormatting.YELLOW)));
        return 1;
    }

    private static int executeLocalToolTarget(CommandContext<FabricClientCommandSource> ctx) {
        FabricClientCommandSource source = ctx.getSource();
        if (!requireLocalUsable(source)) {
            return 0;
        }
        var nodes = ctx.getNodes();
        String raw = nodes.isEmpty() ? "" : nodes.get(nodes.size() - 1).getRange().get(ctx.getInput()).trim();
        if ("hand".equalsIgnoreCase(raw)) {
            return executeLocalToolHand(source);
        }
        if ("reset".equalsIgnoreCase(raw)) {
            return executeLocalToolReset(source);
        }
        return executeLocalToolItem(source, ctx.getArgument("target", Identifier.class));
    }

    private static int executeLocalToolHand(FabricClientCommandSource source) {
        var player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendError(PaveletMessages.blueprintError(
                    "pavelet.blueprint.hold_item_first",
                    "Hold an item in your main hand first."));
            return 0;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(held.getItem());
        return bindLocalTool(source, itemId);
    }

    private static int executeLocalToolReset(FabricClientCommandSource source) {
        return bindLocalTool(source, PlayerPaveletData.getDefaultBoundTool());
    }

    private static int executeLocalToolItem(FabricClientCommandSource source, Identifier itemId) {
        if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)
                || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            source.sendError(PaveletMessages.blueprintError(
                    "pavelet.blueprint.unknown_item",
                    "Unknown or invalid item: %s", String.valueOf(itemId)));
            return 0;
        }
        return bindLocalTool(source, itemId);
    }

    private static int bindLocalTool(FabricClientCommandSource source, Identifier itemId) {
        var player = source.getPlayer();
        PlayerPaveletData current = ClientInteractionHandler.getPlayerData(player);
        ClientInteractionHandler.setPlayerData(player, current.withBoundTool(itemId));
        ClientInteractionHandler.resetPendingBuildConfirm();
        source.sendFeedback(PaveletMessages.blueprint(
                "pavelet.blueprint.bound_tool_set",
                "Bound tool set to %s",
                ChatFormatting.GRAY,
                PaveletMessages.styled(itemId.toString(), ChatFormatting.YELLOW)));
        return 1;
    }

    private static int executeLocalStatus(FabricClientCommandSource source) {
        PlayerPaveletData data = ClientInteractionHandler.getPlayerData(source.getPlayer());
        PathPreset preset = PathPresetManager.getClientPreset(data.activePreset());
        String presetName = PaveletHudOverlay.resolvePresetDisplayName(preset, data.activePreset());
        int wpCount = ClientWaypointSession.getInstance().size();
        Component modeLabel = data.enabled()
                ? Component.translatableWithFallback("pavelet.status.on", "ON").withStyle(ChatFormatting.GREEN)
                : Component.translatableWithFallback("pavelet.status.off", "OFF").withStyle(ChatFormatting.RED);
        Component lockState = PaveletServerState.isStencilLocked()
                ? Component.translatableWithFallback("pavelet.status.locked", "LOCKED").withStyle(ChatFormatting.YELLOW)
                : Component.translatableWithFallback("pavelet.status.unlocked", "Unlocked").withStyle(ChatFormatting.GREEN);

        MutableComponent msg = PaveletMessages.body("pavelet.blueprint.status_header", "[Pavelet Blueprint Status]", ChatFormatting.GOLD)
                .append("\n  ")
                .append(PaveletMessages.body("pavelet.blueprint.status_line1", "Mode: %s | Stencil: %s",
                        ChatFormatting.GRAY, modeLabel, lockState))
                .append("\n  ")
                .append(PaveletMessages.body("pavelet.blueprint.status_line2", "Preset: %s | Radius: %s",
                        ChatFormatting.GRAY,
                        PaveletMessages.styled(presetName, ChatFormatting.YELLOW),
                        PaveletMessages.styled(String.valueOf(data.radiusOverride()), ChatFormatting.YELLOW)))
                .append("\n  ")
                .append(PaveletMessages.body("pavelet.blueprint.status_line3", "Bound Tool: %s | Waypoints: %s",
                        ChatFormatting.GRAY,
                        PaveletMessages.styled(data.boundTool().toString(), ChatFormatting.YELLOW),
                        PaveletMessages.styled(String.valueOf(wpCount), ChatFormatting.YELLOW)))
                .append("\n  ");
        Component openMenuBtn = Component.translatableWithFallback("pavelet.help.open_menu_btn", "[⚙ Open Menu]")
                .withStyle(Style.EMPTY
                        .withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.RunCommand("/pvl menu"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatableWithFallback(
                                        "pavelet.help.open_menu_hover",
                                        "Click to open Pavelet Configuration & Presets")
                                        .withStyle(ChatFormatting.GRAY))));
        msg.append(openMenuBtn);
        source.sendFeedback(msg);
        return 1;
    }
}
