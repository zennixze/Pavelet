package com.pavelet.server.command;

import com.mojang.brigadier.CommandDispatcher;
import com.pavelet.compat.CommonCompat;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.permission.PaveletPermissions;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.function.Predicate;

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
        Predicate<CommandSourceStack> rootReq = PaveletPermissions.anyCommandRequirement(
                PaveletPermissions.PAVELET_USE, 0,
                PaveletPermissions.PAVELET_WAYPOINT_USE, 0,
                PaveletPermissions.PAVELET_ADMIN, 2
        );
        Predicate<CommandSourceStack> useReq = PaveletPermissions.commandRequirement(PaveletPermissions.PAVELET_USE, 0);
        Predicate<CommandSourceStack> waypointReq = PaveletPermissions.commandRequirement(PaveletPermissions.PAVELET_WAYPOINT_USE, 0);
        Predicate<CommandSourceStack> adminReq = PaveletPermissions.commandRequirement(PaveletPermissions.PAVELET_ADMIN, 2);
        Predicate<CommandSourceStack> configReq = PaveletPermissions.anyCommandRequirement(
                PaveletPermissions.PAVELET_USE, 0,
                PaveletPermissions.PAVELET_ADMIN, 2,
                null, 0
        );

        var paveletRoot = Commands.literal("pavelet")
                .requires(rootReq)
                .executes(PaveletCommandHandlers::executeToggle)
                .then(Commands.literal("toggle").requires(useReq).executes(PaveletCommandHandlers::executeToggle))
                .then(Commands.literal("on").requires(useReq).executes(PaveletCommandHandlers::executeOn))
                .then(Commands.literal("off").requires(useReq).executes(PaveletCommandHandlers::executeOff))
                .then(Commands.literal("preset").requires(useReq).then(Commands.argument("preset", IdentifierArgument.id())
                        .suggests(CommonCompat.customSuggestions(b -> CommonCompat.suggestResource(PathPresetManager.getAllPresetIds(), b)))
                        .executes(PaveletCommandHandlers::executePreset)))
                .then(Commands.literal("radius").requires(useReq).then(Commands.argument("radius", CommonCompat.integerArgument(1, 5))
                        .executes(PaveletCommandHandlers::executeRadius)))
                .then(Commands.literal("tool").requires(useReq)
                        .executes(PaveletCommandHandlers::executeToolStatus)
                        .then(Commands.literal("hand").executes(PaveletCommandHandlers::executeToolHand))
                        .then(Commands.literal("reset").executes(PaveletCommandHandlers::executeToolReset))
                        .then(Commands.argument("item", IdentifierArgument.id())
                                .suggests(CommonCompat.customSuggestions(b -> CommonCompat.suggestResource(BuiltInRegistries.ITEM.keySet(), b)))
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
                        .requires(configReq)
                        .executes(PaveletCommandHandlers::executeConfig)
                        .then(Commands.literal("defaultTool")
                                .requires(adminReq)
                                .then(Commands.argument("item", IdentifierArgument.id())
                                        .suggests(CommonCompat.customSuggestions(b -> CommonCompat.suggestResource(BuiltInRegistries.ITEM.keySet(), b)))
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
