package com.pavelet.server.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.interaction.ServerInteractionHandler;
import com.pavelet.server.permission.PaveletPermissions;
import com.pavelet.server.session.ServerCustomPresetManager;
import com.pavelet.server.session.ServerWaypointSession;
import com.pavelet.util.PaveletMessages;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;
import java.util.Optional;

/**
 * Command execution handlers for Pavelet Brigadier commands.
 */
final class PaveletCommandHandlers {

    private PaveletCommandHandlers() {}

    private static int setEnabled(CommandContext<CommandSourceStack> context, ServerPlayer player, boolean enabled) {
        if (!requireModifiableGamemode(context, player)) return 0;
        setPlayerData(player, getPlayerData(player).withEnabled(enabled));
        Component msg = enabled
                ? PaveletMessages.success("pavelet.hud.toggle_on", "Enabled")
                : PaveletMessages.prefixed("pavelet.hud.toggle_off", "Disabled", ChatFormatting.RED);
        sendPlayerFeedback(context, player, msg, true);
        if (enabled) {
            ServerInteractionHandler.sendVanillaClientHintIfNeeded(player);
        }
        return 1;
    }

    static int executeToggle(CommandContext<CommandSourceStack> context) {
        if (!PaveletPermissions.check(context.getSource(), PaveletPermissions.PAVELET_USE, 0)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.no_permission_use", "You do not have permission to use Pavelet."));
            return 0;
        }
        ServerPlayer player = getPlayerOrFail(context);
        return player == null ? 0 : setEnabled(context, player, !getPlayerData(player).enabled());
    }

    static int executeOn(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        return player == null ? 0 : setEnabled(context, player, true);
    }

    static int executeOff(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        return player == null ? 0 : setEnabled(context, player, false);
    }

    static int executePreset(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        Identifier presetId = IdentifierArgument.getId(context, "preset");
        if (!PathPresetManager.hasPreset(presetId)) {
            context.getSource().sendFailure(PaveletMessages.body(
                    "pavelet.cmd.unknown_preset", "Unknown preset ID: %s", ChatFormatting.RED, presetId.toString()));
            return 0;
        }
        ServerCustomPresetManager.clearPersonalPreset(player.getUUID());
        setPlayerData(player, getPlayerData(player).withPreset(presetId));
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        if (!session.isEmpty()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
        }
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.preset_set", "Active preset set to: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(presetId.toString(), ChatFormatting.YELLOW));
        sendPlayerFeedback(context, player, msg, true);
        return 1;
    }

    static int executeRadius(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        int radius = IntegerArgumentType.getInteger(context, "radius");
        setPlayerData(player, getPlayerData(player).withRadius(radius));
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        if (!session.isEmpty()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
        }
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.radius_set", "Path radius set to: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(String.valueOf(radius), ChatFormatting.YELLOW));
        sendPlayerFeedback(context, player, msg, true);
        return 1;
    }

    static int executeToolStatus(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.bound_tool_status", "Currently bound tool: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(getPlayerData(player).boundTool().toString(), ChatFormatting.YELLOW));
        context.getSource().sendSuccess(() -> msg, false);
        return 1;
    }

    static int executeToolHand(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            context.getSource().sendFailure(PaveletMessages.body(
                    "pavelet.cmd.bind_empty_hand",
                    "Cannot bind empty hand. Hold an item in your main hand.",
                    ChatFormatting.RED));
            return 0;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(held.getItem());
        setPlayerData(player, getPlayerData(player).withBoundTool(itemId));
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.bound_tool_set", "Bound tool set to: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(itemId.toString(), ChatFormatting.YELLOW));
        sendPlayerFeedback(context, player, msg, true);
        return 1;
    }

    static int executeToolReset(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        Identifier defaultTool = PlayerPaveletData.getDefaultBoundTool();
        setPlayerData(player, getPlayerData(player).withBoundTool(defaultTool));
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.bound_tool_reset", "Bound tool reset to default: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(defaultTool.toString(), ChatFormatting.YELLOW));
        sendPlayerFeedback(context, player, msg, true);
        return 1;
    }

    static int executeToolItem(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        Identifier itemId = IdentifierArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            context.getSource().sendFailure(PaveletMessages.body(
                    "pavelet.cmd.unknown_item", "Unknown or invalid item ID: %s", ChatFormatting.RED, itemId.toString()));
            return 0;
        }
        setPlayerData(player, getPlayerData(player).withBoundTool(itemId));
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.bound_tool_set", "Bound tool set to: %s", ChatFormatting.GRAY,
                PaveletMessages.styled(itemId.toString(), ChatFormatting.YELLOW));
        sendPlayerFeedback(context, player, msg, true);
        return 1;
    }

    static int executeServerDefaultTool(CommandContext<CommandSourceStack> context) {
        Identifier itemId = IdentifierArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            context.getSource().sendFailure(PaveletMessages.body(
                    "pavelet.cmd.unknown_item", "Unknown or invalid item ID: %s", ChatFormatting.RED, itemId.toString()));
            return 0;
        }
        PaveletConfig.getInstance().defaultTool = itemId.toString();
        PaveletConfig.save();

        MinecraftServer server = context.getSource().getServer();
        if (server != null) {
            PaveletConfig cfg = PaveletConfig.getInstance();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (ServerPlayNetworking.canSend(p, SyncServerConfigPayload.TYPE)) {
                    ServerPlayNetworking.send(p, SyncServerConfigPayload.fromConfig(cfg, p));
                }
            }
        }

        Component msg = PaveletMessages.success(
                "pavelet.cmd.server_default_tool_updated",
                "Server default bound tool updated to: %s",
                PaveletMessages.styled(itemId.toString(), ChatFormatting.YELLOW));
        context.getSource().sendSuccess(() -> msg, true);
        return 1;
    }

    static int executeUndoWaypoint(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.waypoints_disabled_gamemode",
                    "Waypoint actions are not available in Spectator or Adventure mode!"));
            return 0;
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        Optional<BlockPos> undone = session.undoWaypoint();
        ServerInteractionHandler.syncWaypoints(player, session);
        if (undone.isPresent()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, session.isEmpty());
            if (player.level() instanceof ServerLevel serverLevel) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.DISPENSER_DISPENSE, SoundSource.PLAYERS, 0.7f, 1.5f);
            }
            Component msg = PaveletMessages.prefixed(
                    "pavelet.hud.waypoint_undo",
                    "Undid waypoint at %s (%s remaining)",
                    ChatFormatting.GRAY,
                    undone.get().toShortString(), session.size());
            sendPlayerFeedback(context, player, msg, true);
            return 1;
        }
        context.getSource().sendFailure(PaveletMessages.body(
                "pavelet.cmd.no_waypoints_undo", "No active waypoints to undo.", ChatFormatting.RED));
        return 0;
    }

    static int executeRedoWaypoint(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.waypoints_disabled_gamemode",
                    "Waypoint actions are not available in Spectator or Adventure mode!"));
            return 0;
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        Optional<BlockPos> redone = session.redoWaypoint();
        ServerInteractionHandler.syncWaypoints(player, session);
        if (redone.isPresent()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
            if (player.level() instanceof ServerLevel serverLevel) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            Component msg = PaveletMessages.prefixed(
                    "pavelet.cmd.waypoint_redo",
                    "Redid waypoint at %s (%s total).",
                    ChatFormatting.GRAY,
                    redone.get().toShortString(), session.size());
            sendPlayerFeedback(context, player, msg, true);
            return 1;
        }
        context.getSource().sendFailure(PaveletMessages.body(
                "pavelet.cmd.no_waypoints_redo", "No waypoints to redo.", ChatFormatting.RED));
        return 0;
    }

    static int executeUndoPath(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!CreativePathHistoryManager.isCreativePlayer(player)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.undo_creative_only",
                    "Path undo is only available in Creative mode!"));
            return 0;
        }
        CreativePathHistoryManager.UndoRedoResult result = CreativePathHistoryManager.getInstance().undoWithResult(player);
        if (result.isSuccess()) {
            Component msg = PaveletMessages.success(
                    "pavelet.cmd.undo_path_success",
                    "Undid path (%s blocks restored).", result.blocksRestored());
            sendPlayerFeedback(context, player, msg, true);
            return 1;
        }
        Component msg = result.message() != null
                ? result.message()
                : PaveletMessages.error("pavelet.cmd.undo_empty", "Nothing left to undo!");
        player.sendSystemMessage(msg, true);
        context.getSource().sendFailure(msg);
        return 0;
    }

    static int executeRedoPath(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!CreativePathHistoryManager.isCreativePlayer(player)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.redo_creative_only",
                    "Path redo is only available in Creative mode!"));
            return 0;
        }
        CreativePathHistoryManager.UndoRedoResult result = CreativePathHistoryManager.getInstance().redoWithResult(player);
        if (result.isSuccess()) {
            Component msg = PaveletMessages.success(
                    "pavelet.cmd.redo_path_success",
                    "Redid path (%s blocks restored).", result.blocksRestored());
            sendPlayerFeedback(context, player, msg, true);
            return 1;
        }
        Component msg = result.message() != null
                ? result.message()
                : PaveletMessages.error("pavelet.cmd.redo_empty", "Nothing left to redo!");
        player.sendSystemMessage(msg, true);
        context.getSource().sendFailure(msg);
        return 0;
    }

    static int executeCancel(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        ServerInteractionHandler.clearOverridePrompt(player.getUUID());
        boolean hadUpfrontDeductions = PathBuildQueue.getInstance().getActiveTask(player.getUUID())
                .map(PathBuildTask::hasUpfrontDeductions)
                .orElse(false);
        boolean cancelled = PathBuildQueue.getInstance().cancelAndRefundTask(player);
        if (cancelled) {
            Component msg = hadUpfrontDeductions
                    ? PaveletMessages.warn("pavelet.cmd.cancelled_refund",
                            "Path construction cancelled. Remaining materials refunded.")
                    : PaveletMessages.warn("pavelet.cmd.cancelled",
                            "Path construction cancelled.");
            sendPlayerFeedback(context, player, msg, true);
            ServerInteractionHandler.clearActiveBuildVisual(player);
            if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
            }
            return 1;
        }
        context.getSource().sendFailure(PaveletMessages.error(
                "pavelet.cmd.no_active_build", "No active path construction to cancel."));
        return 0;
    }

    static int executeConfirm(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        PlayerPaveletData data = getPlayerData(player);
        ServerCustomPresetManager.ResolvedPreset resolved =
                ServerCustomPresetManager.resolvePreset(player, data.activePreset());
        if (resolved.missingOrDisallowed() || resolved.preset() == null) {
            setPlayerData(player, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.hud.personal_preset_unavailable",
                    "Active personal preset is unavailable or disabled on this server. Reverted to default preset."));
            return 0;
        }
        return ServerInteractionHandler.handlePathConfirmWithResult(
                player, session, resolved.preset(), data.radiusOverride(), !resolved.isPersonal()) ? 1 : 0;
    }

    static int executeClear(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        int count = session.size();
        session.clearWaypoints();
        ServerInteractionHandler.syncWaypoints(player, session);
        ServerInteractionHandler.broadcastCoopWaypoints(player, session, true);
        Component msg = PaveletMessages.prefixed(
                "pavelet.cmd.cleared_waypoints", "Cleared %s active waypoint(s).", ChatFormatting.GRAY, count);
        context.getSource().sendSuccess(() -> msg, false);
        return 1;
    }

    static int executeConfig(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        PlayerPaveletData d = getPlayerData(player);
        ServerWaypointSession s = ServerWaypointSession.getSession(player.getUUID());
        Component stateLabel = d.enabled()
                ? Component.translatableWithFallback("pavelet.status.on", "ON").withStyle(ChatFormatting.GREEN)
                : Component.translatableWithFallback("pavelet.status.off", "OFF").withStyle(ChatFormatting.RED);
        MutableComponent msg = PaveletMessages.body("pavelet.cmd.status_header", "=== Pavelet Status ===", ChatFormatting.GOLD)
                .append("\n")
                .append(PaveletMessages.body("pavelet.cmd.status_enabled", "Enabled: %s", ChatFormatting.GRAY, stateLabel))
                .append("\n")
                .append(PaveletMessages.body("pavelet.cmd.status_preset", "Active Preset: %s", ChatFormatting.GRAY,
                        PaveletMessages.styled(d.activePreset().toString(), ChatFormatting.YELLOW)))
                .append("\n")
                .append(PaveletMessages.body("pavelet.cmd.status_radius", "Path Radius: %s", ChatFormatting.GRAY,
                        PaveletMessages.styled(String.valueOf(d.radiusOverride()), ChatFormatting.YELLOW)))
                .append("\n")
                .append(PaveletMessages.body("pavelet.cmd.status_tool", "Bound Tool: %s", ChatFormatting.GRAY,
                        PaveletMessages.styled(d.boundTool().toString(), ChatFormatting.YELLOW)))
                .append("\n")
                .append(PaveletMessages.body("pavelet.cmd.status_waypoints", "Active Waypoints: %s", ChatFormatting.GRAY,
                        PaveletMessages.styled(String.valueOf(s.size()), ChatFormatting.YELLOW)));
        context.getSource().sendSuccess(() -> msg, false);
        return 1;
    }

    static int executeHelp(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        boolean hasPaveletClient = player != null
                && ServerPlayNetworking.canSend(player, SyncServerConfigPayload.TYPE);
        Component helpMsg = buildServerHelpMessage(hasPaveletClient);
        context.getSource().sendSuccess(() -> helpMsg, false);
        return 1;
    }

    static Component buildServerHelpMessage(boolean hasPaveletClient) {
        return PaveletMessages.buildHelpMessage("K", false, hasPaveletClient);
    }

    static int executeMenu(CommandContext<CommandSourceStack> context) {
        // Modded clients intercept /pvl menu locally; reaching the server means a vanilla client or console.
        context.getSource().sendSuccess(() -> PaveletMessages.warn(
                "pavelet.help.menu_requires_client",
                "The in-game configuration menu requires the Pavelet client mod. Use /pvl help for server commands."), false);
        return 1;
    }

    static int executeReload(CommandContext<CommandSourceStack> context) {
        PaveletConfig.load();
        MinecraftServer server = context.getSource().getServer();
        // Reload through server ResourceManager when available so datapack presets are preserved
        PathPresetManager.reloadFromResourceManager(server != null ? server.getResourceManager() : null);

        if (server != null) {
            var presetsPayload = new SyncPresetsPayload(
                    PathPresetManager.getAllPresetIds().stream()
                            .map(PathPresetManager::getPreset)
                            .filter(Objects::nonNull)
                            .toList()
            );
            PaveletConfig cfg = PaveletConfig.getInstance();

            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                boolean revokedPersonal = ServerCustomPresetManager.revalidateOrClearOnReload(p);
                if (ServerPlayNetworking.canSend(p, SyncPresetsPayload.TYPE)) {
                    ServerPlayNetworking.send(p, presetsPayload);
                }
                if (ServerPlayNetworking.canSend(p, SyncServerConfigPayload.TYPE)) {
                    ServerPlayNetworking.send(p, SyncServerConfigPayload.fromConfig(cfg, p));
                }
                PlayerPaveletData data = getPlayerData(p);
                if (data != null
                        && !PathPresetManager.hasPreset(data.activePreset())
                        && !ServerCustomPresetManager.hasMatchingPersonalPreset(p.getUUID(), data.activePreset())) {
                    setPlayerData(p, data.withPreset(PlayerPaveletData.DEFAULT_PRESET));
                    if (revokedPersonal) {
                        p.sendSystemMessage(PaveletMessages.error(
                                "pavelet.hud.personal_preset_disabled",
                                "Custom personal presets are disabled on this server."), true);
                    }
                    ServerWaypointSession session = ServerWaypointSession.getSession(p.getUUID());
                    if (!session.isEmpty()) {
                        ServerInteractionHandler.broadcastCoopWaypoints(p, session, false);
                    }
                }
            }
        }

        Component msg = PaveletMessages.success(
                "pavelet.cmd.reloaded",
                "Configuration and presets reloaded successfully (active waypoint sessions & datapacks preserved).");
        context.getSource().sendSuccess(() -> msg, true);
        return 1;
    }

    private static boolean requireModifiableGamemode(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(PaveletMessages.error(
                    "pavelet.cmd.disabled_gamemode",
                    "This command is disabled in Spectator or Adventure mode!"));
            return false;
        }
        return true;
    }

    private static ServerPlayer getPlayerOrFail(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(PaveletMessages.body(
                    "pavelet.cmd.player_only",
                    "This command can only be executed by a player.",
                    ChatFormatting.RED));
        }
        return player;
    }

    private static void sendPlayerFeedback(CommandContext<CommandSourceStack> context, ServerPlayer player, Component message, boolean actionbar) {
        if (actionbar && player != null) player.sendSystemMessage(message, true);
        context.getSource().sendSuccess(() -> message, false);
    }

    private static PlayerPaveletData getPlayerData(ServerPlayer player) {
        return ServerInteractionHandler.getPlayerData(player);
    }

    private static void setPlayerData(ServerPlayer player, PlayerPaveletData data) {
        ServerInteractionHandler.setPlayerData(player, data);
    }
}
