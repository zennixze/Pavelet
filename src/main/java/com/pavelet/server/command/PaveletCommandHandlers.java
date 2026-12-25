package com.pavelet.server.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.server.history.CreativePathHistoryManager;
import com.pavelet.server.interaction.ServerInteractionHandler;
import com.pavelet.server.permission.PaveletPermissions;
import com.pavelet.server.session.ServerCustomPresetManager;
import com.pavelet.server.session.ServerWaypointSession;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;
import java.util.Optional;

/**
 * Command execution handlers for Pavelet brigadier commands.
 */
final class PaveletCommandHandlers {

    private PaveletCommandHandlers() {}

    private static int setEnabled(CommandContext<CommandSourceStack> context, ServerPlayer player, boolean enabled) {
        if (!requireModifiableGamemode(context, player)) return 0;
        setPlayerData(player, getPlayerData(player).withEnabled(enabled));
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] " + (enabled ? "§aEnabled" : "§cDisabled")), true);
        if (enabled) {
            ServerInteractionHandler.sendVanillaClientHintIfNeeded(player);
        }
        return 1;
    }

    static int executeToggle(CommandContext<CommandSourceStack> context) {
        if (!PaveletPermissions.check(context.getSource(), PaveletPermissions.PAVELET_USE, 0)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] You do not have permission to use Pavelet."));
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
            context.getSource().sendFailure(Component.literal("§cUnknown preset ID: " + presetId));
            return 0;
        }
        ServerCustomPresetManager.clearPersonalPreset(player.getUUID());
        setPlayerData(player, getPlayerData(player).withPreset(presetId));
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        if (!session.isEmpty()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
        }
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Active preset set to: §e" + presetId), true);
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
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Path radius set to: §e" + radius), true);
        return 1;
    }

    static int executeToolStatus(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        context.getSource().sendSuccess(() -> Component.literal("§7[§6Pavelet§7] Currently bound tool: §e" + getPlayerData(player).boundTool()), false);
        return 1;
    }

    static int executeToolHand(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            context.getSource().sendFailure(Component.literal("§cCannot bind empty hand. Hold an item in your main hand."));
            return 0;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(held.getItem());
        setPlayerData(player, getPlayerData(player).withBoundTool(itemId));
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Bound tool set to: §e" + itemId), true);
        return 1;
    }

    static int executeToolReset(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        Identifier defaultTool = PlayerPaveletData.getDefaultBoundTool();
        setPlayerData(player, getPlayerData(player).withBoundTool(defaultTool));
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Bound tool reset to default: §e" + defaultTool), true);
        return 1;
    }

    static int executeToolItem(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null || !requireModifiableGamemode(context, player)) return 0;
        Identifier itemId = IdentifierArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            context.getSource().sendFailure(Component.literal("§cUnknown or invalid item ID: " + itemId));
            return 0;
        }
        setPlayerData(player, getPlayerData(player).withBoundTool(itemId));
        sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Bound tool set to: §e" + itemId), true);
        return 1;
    }

    static int executeServerDefaultTool(CommandContext<CommandSourceStack> context) {
        Identifier itemId = IdentifierArgument.getId(context, "item");
        if (!BuiltInRegistries.ITEM.containsKey(itemId) || BuiltInRegistries.ITEM.getValue(itemId) == Items.AIR) {
            context.getSource().sendFailure(Component.literal("§cUnknown or invalid item ID: " + itemId));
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

        context.getSource().sendSuccess(() -> Component.literal("§7[§6Pavelet§7] §aServer default bound tool updated to: §e" + itemId), true);
        return 1;
    }

    static int executeUndoWaypoint(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] Waypoint actions are not available in Spectator or Adventure mode!"));
            return 0;
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        Optional<BlockPos> undone = session.undoWaypoint();
        ServerInteractionHandler.syncWaypoints(player, session);
        if (undone.isPresent()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, session.isEmpty());
            if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        net.minecraft.sounds.SoundEvents.DISPENSER_DISPENSE,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.5f);
            }
            sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Undid waypoint at " + undone.get().toShortString() + " (" + session.size() + " remaining)."), true);
            return 1;
        } else {
            context.getSource().sendFailure(Component.literal("§cNo active waypoints to undo."));
            return 0;
        }
    }

    static int executeRedoWaypoint(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] Waypoint actions are not available in Spectator or Adventure mode!"));
            return 0;
        }
        ServerWaypointSession session = ServerWaypointSession.getSession(player.getUUID());
        Optional<BlockPos> redone = session.redoWaypoint();
        ServerInteractionHandler.syncWaypoints(player, session);
        if (redone.isPresent()) {
            ServerInteractionHandler.broadcastCoopWaypoints(player, session, false);
            if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            sendPlayerFeedback(context, player, Component.literal("§7[§6Pavelet§7] Redid waypoint at " + redone.get().toShortString() + " (" + session.size() + " total)."), true);
            return 1;
        } else {
            context.getSource().sendFailure(Component.literal("§cNo waypoints to redo."));
            return 0;
        }
    }

    static int executeUndoPath(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!CreativePathHistoryManager.isCreativePlayer(player)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] Path undo is only available in Creative mode!"));
            return 0;
        }
        CreativePathHistoryManager.UndoRedoResult result = CreativePathHistoryManager.getInstance().undoWithResult(player);
        if (result.isSuccess()) {
            sendPlayerFeedback(context, player, Component.literal("§a[Pavelet] Undid path (" + result.blocksRestored() + " blocks restored)."), true);
            return 1;
        } else {
            String msg = result.message() != null ? result.message() : "§c[Pavelet] Nothing left to undo!";
            player.sendSystemMessage(Component.literal(msg), true);
            context.getSource().sendFailure(Component.literal(msg));
            return 0;
        }
    }

    static int executeRedoPath(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        if (!CreativePathHistoryManager.isCreativePlayer(player)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] Path redo is only available in Creative mode!"));
            return 0;
        }
        CreativePathHistoryManager.UndoRedoResult result = CreativePathHistoryManager.getInstance().redoWithResult(player);
        if (result.isSuccess()) {
            sendPlayerFeedback(context, player, Component.literal("§a[Pavelet] Redid path (" + result.blocksRestored() + " blocks restored)."), true);
            return 1;
        } else {
            String msg = result.message() != null ? result.message() : "§c[Pavelet] Nothing left to redo!";
            player.sendSystemMessage(Component.literal(msg), true);
            context.getSource().sendFailure(Component.literal(msg));
            return 0;
        }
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
            String msg = hadUpfrontDeductions
                    ? "§7[§6Pavelet§7] §ePath construction cancelled. Remaining materials refunded."
                    : "§7[§6Pavelet§7] §ePath construction cancelled.";
            sendPlayerFeedback(context, player, Component.literal(msg), true);
            ServerInteractionHandler.clearActiveBuildVisual(player);
            if (ServerPlayNetworking.canSend(player, BuildProgressPayload.TYPE)) {
                ServerPlayNetworking.send(player, new BuildProgressPayload(0, 0, false, true));
            }
            return 1;
        } else {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] No active path construction to cancel."));
            return 0;
        }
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
            context.getSource().sendFailure(Component.translatableWithFallback(
                    "pavelet.hud.personal_preset_unavailable",
                    "§c[Pavelet] Active personal preset is unavailable or disabled on this server. Reverted to default preset."));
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
        context.getSource().sendSuccess(() -> Component.literal("§7[§6Pavelet§7] Cleared " + count + " active waypoint(s)."), false);
        return 1;
    }

    static int executeConfig(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = getPlayerOrFail(context);
        if (player == null) return 0;
        PlayerPaveletData d = getPlayerData(player);
        ServerWaypointSession s = ServerWaypointSession.getSession(player.getUUID());
        String msg = String.format("§6=== Pavelet Status ===\n§7Enabled: %s\n§7Active Preset: §e%s\n§7Path Radius: §e%d\n§7Bound Tool: §e%s\n§7Active Waypoints: §e%d",
                d.enabled() ? "§aON" : "§cOFF", d.activePreset(), d.radiusOverride(), d.boundTool(), s.size());
        context.getSource().sendSuccess(() -> Component.literal(msg), false);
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
        MutableComponent root = Component.translatableWithFallback(
                "pavelet.help.header",
                "§6=== Pavelet Quick Guide ===\n");
        root.append(Component.translatableWithFallback(
                "pavelet.help.controls",
                "§eControls: §fShift+LMB §7Toggle | §fRMB §7Add Point | §fShift+RMB §7Build/Lock | §fShift+RMB (Air) §7Undo\n"));
        root.append(Component.translatableWithFallback(
                "pavelet.help.scroll",
                "§eQuick Adjust: §fShift+Scroll §7Preset | §fR+Scroll §7Width (1-5) | §f[%s] §7Open Menu\n",
                "K"));
        root.append(Component.translatableWithFallback(
                "pavelet.help.commands",
                "§eCommands: §f/pvl toggle|preset|radius|tool|confirm|cancel|undo|redo|clear|status|menu\n"));
        if (hasPaveletClient) {
            Component openMenuBtn = Component.translatableWithFallback("pavelet.help.open_menu_btn", "§b[⚙ Open Menu]")
                    .withStyle(Style.EMPTY
                            .withClickEvent(new ClickEvent.RunCommand("/pvl menu"))
                            .withHoverEvent(new HoverEvent.ShowText(
                                    Component.translatableWithFallback(
                                            "pavelet.help.open_menu_hover",
                                            "§7Click to open Pavelet Configuration & Presets"))));
            root.append(Component.literal("  ")).append(openMenuBtn);
        } else {
            root.append(Component.translatableWithFallback(
                    "pavelet.help.vanilla_client_note",
                    "§7Tip: Install the Pavelet client mod for live 3D previews, scroll controls, and the in-game menu."));
        }
        return root;
    }

    static int executeMenu(CommandContext<CommandSourceStack> context) {
        // Modded clients intercept /pvl menu locally before sending a packet; reaching the server means
        // the caller is either a vanilla client without Pavelet installed or the server console.
        context.getSource().sendSuccess(() -> Component.translatableWithFallback(
                "pavelet.help.menu_requires_client",
                "§e[Pavelet] The in-game configuration menu requires the Pavelet client mod. Use /pvl help for server commands."), false);
        return 1;
    }

    static int executeReload(CommandContext<CommandSourceStack> context) {
        PaveletConfig.load();
        MinecraftServer server = context.getSource().getServer();
        // Reload through server ResourceManager when available so datapack presets are preserved!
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
                        p.sendSystemMessage(Component.translatableWithFallback(
                                "pavelet.hud.personal_preset_disabled",
                                "§c[Pavelet] Custom personal presets are disabled on this server."), true);
                    }
                    ServerWaypointSession session = ServerWaypointSession.getSession(p.getUUID());
                    if (!session.isEmpty()) {
                        ServerInteractionHandler.broadcastCoopWaypoints(p, session, false);
                    }
                }
            }
        }

        context.getSource().sendSuccess(() -> Component.literal("§7[§6Pavelet§7] §aConfiguration and presets reloaded successfully (active waypoint sessions & datapacks preserved)."), true);
        return 1;
    }

    private static boolean requireModifiableGamemode(CommandContext<CommandSourceStack> context, ServerPlayer player) {
        if (!ServerInteractionHandler.canPlayerModifyWorld(player)) {
            context.getSource().sendFailure(Component.literal("§c[Pavelet] This command is disabled in Spectator or Adventure mode!"));
            return false;
        }
        return true;
    }

    private static ServerPlayer getPlayerOrFail(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal("§cThis command can only be executed by a player."));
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
