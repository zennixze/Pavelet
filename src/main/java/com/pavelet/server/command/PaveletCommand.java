package com.pavelet.server.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.permission.PaveletPermissions;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Brigadier command hierarchy for Pavelet (/pavelet and /pvl).
 * Provides player and admin control over presets, radius, tools, undo, cancel, clear, and reload.
 */
public final class PaveletCommand {

    private PaveletCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                CommandBuildContext registryAccess,
                                Commands.CommandSelection environment) {
        register(dispatcher);
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        java.util.function.Predicate<CommandSourceStack> rootReq = source ->
                PaveletPermissions.check(source, PaveletPermissions.PAVELET_USE, 0)
                        || PaveletPermissions.check(source, PaveletPermissions.PAVELET_WAYPOINT_USE, 0)
                        || PaveletPermissions.check(source, PaveletPermissions.PAVELET_ADMIN, 2);
        java.util.function.Predicate<CommandSourceStack> useReq = source ->
                PaveletPermissions.check(source, PaveletPermissions.PAVELET_USE, 0);
        java.util.function.Predicate<CommandSourceStack> waypointReq = source ->
                PaveletPermissions.check(source, PaveletPermissions.PAVELET_WAYPOINT_USE, 0);
        java.util.function.Predicate<CommandSourceStack> adminReq = source ->
                PaveletPermissions.check(source, PaveletPermissions.PAVELET_ADMIN, 2);

        var paveletRoot = Commands.literal("pavelet")
                .requires(rootReq)
                .executes(PaveletCommandHandlers::executeToggle)
                .then(Commands.literal("toggle").requires(useReq).executes(PaveletCommandHandlers::executeToggle))
                .then(Commands.literal("on").requires(useReq).executes(PaveletCommandHandlers::executeOn))
                .then(Commands.literal("off").requires(useReq).executes(PaveletCommandHandlers::executeOff))
                .then(Commands.literal("preset").requires(useReq).then(Commands.argument("preset", IdentifierArgument.id())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(PathPresetManager.getAllPresetIds(), b))
                        .executes(PaveletCommandHandlers::executePreset)))
                .then(Commands.literal("radius").requires(useReq).then(Commands.argument("radius", IntegerArgumentType.integer(1, 5))
                        .executes(PaveletCommandHandlers::executeRadius)))
                .then(Commands.literal("tool").requires(useReq)
                        .executes(PaveletCommandHandlers::executeToolStatus)
                        .then(Commands.literal("hand").executes(PaveletCommandHandlers::executeToolHand))
                        .then(Commands.literal("reset").executes(PaveletCommandHandlers::executeToolReset))
                        .then(Commands.argument("item", IdentifierArgument.id())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), b))
                                .executes(PaveletCommandHandlers::executeToolItem)))
                .then(Commands.literal("undo")
                        .requires(waypointReq)
                        .executes(PaveletCommandHandlers::executeUndoWaypoint)
                        .then(Commands.literal("waypoint").executes(PaveletCommandHandlers::executeUndoWaypoint))
                        .then(Commands.literal("path").executes(PaveletCommandHandlers::executeUndoPath)))
                .then(Commands.literal("redo")
                        .requires(waypointReq)
                        .executes(PaveletCommandHandlers::executeRedoWaypoint)
                        .then(Commands.literal("waypoint").executes(PaveletCommandHandlers::executeRedoWaypoint))
                        .then(Commands.literal("path").executes(PaveletCommandHandlers::executeRedoPath)))
                .then(Commands.literal("cancel")
                        .requires(waypointReq)
                        .executes(PaveletCommandHandlers::executeCancel))
                .then(Commands.literal("confirm")
                        .requires(waypointReq)
                        .executes(PaveletCommandHandlers::executeConfirm))
                .then(Commands.literal("clear")
                        .requires(waypointReq)
                        .executes(PaveletCommandHandlers::executeClear))
                .then(Commands.literal("config")
                        .requires(source -> useReq.test(source) || adminReq.test(source))
                        .executes(PaveletCommandHandlers::executeConfig)
                        .then(Commands.literal("defaultTool")
                                .requires(adminReq)
                                .then(Commands.argument("item", IdentifierArgument.id())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), b))
                                        .executes(PaveletCommandHandlers::executeServerDefaultTool))))
                .then(Commands.literal("status").requires(useReq).executes(PaveletCommandHandlers::executeConfig))
                .then(Commands.literal("help").requires(rootReq).executes(PaveletCommandHandlers::executeHelp))
                .then(Commands.literal("menu").requires(useReq).executes(PaveletCommandHandlers::executeMenu))
                .then(Commands.literal("reload")
                        .requires(adminReq)
                        .executes(PaveletCommandHandlers::executeReload));

        var rootNode = dispatcher.register(paveletRoot);
        dispatcher.register(Commands.literal("pvl")
                .requires(rootReq)
                .executes(PaveletCommandHandlers::executeToggle)
                .redirect(rootNode));
    }
}
