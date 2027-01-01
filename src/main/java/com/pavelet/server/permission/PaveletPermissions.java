package com.pavelet.server.permission;

//? if >=26.4 {
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
//?}
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Predicate;

/**
 * Centralized permission node definitions and permission resolution helpers for Pavelet.
 * Integrates with Fabric Permissions API via reflection when present, falling back to OP levels.
 */
public final class PaveletPermissions {

    public static final String PAVELET_USE = "pavelet.use";
    public static final String PAVELET_WAYPOINT_USE = "pavelet.waypoint.use";
    public static final String PAVELET_CUSTOM_PRESET = "pavelet.custom_preset";
    public static final String PAVELET_ADMIN = "pavelet.admin";

    private static final MethodHandle SOURCE_CHECK_HANDLE;
    private static final MethodHandle ENTITY_CHECK_HANDLE;

    static {
        MethodHandle sourceHandle = null;
        MethodHandle entityHandle = null;
        try {
            Class<?> permissionsClass = Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            sourceHandle = lookup.findStatic(permissionsClass, "check",
                    MethodType.methodType(boolean.class, CommandSourceStack.class, String.class, int.class));
            entityHandle = lookup.findStatic(permissionsClass, "check",
                    MethodType.methodType(boolean.class, Entity.class, String.class, int.class));
        } catch (Throwable ignored) {
            // Fabric Permissions API not present; clean fallback
        }
        SOURCE_CHECK_HANDLE = sourceHandle;
        ENTITY_CHECK_HANDLE = entityHandle;
    }

    private PaveletPermissions() {
        // Utility class
    }

    /**
     * Converts an integer OP level (0..4) to the corresponding Minecraft PermissionLevel.
     */
    public static PermissionLevel toPermissionLevel(int level) {
        if (level <= 0) {
            return PermissionLevel.ALL;
        } else if (level == 1) {
            return PermissionLevel.MODERATORS;
        } else if (level == 2) {
            return PermissionLevel.GAMEMASTERS;
        } else if (level == 3) {
            return PermissionLevel.ADMINS;
        } else {
            return PermissionLevel.OWNERS;
        }
    }

    /**
     * Converts a dotted permission node string (e.g. {@code pavelet.admin}) into a namespaced {@link Identifier}.
     */
    public static Identifier toPermissionId(String permissionNode) {
        return Identifier.tryParse(permissionNode.contains(":") ? permissionNode : "pavelet:" + permissionNode.replace('.', '_'));
    }

    /**
     * Builds a Brigadier {@code .requires(...)} predicate compatible with Minecraft 26.4's CommandBox validation
     * as well as 26.1–26.3 command registration.
     */
    public static Predicate<CommandSourceStack> commandRequirement(String permissionNode, int fallbackOpLevel) {
        //? if >=26.4 {
        Identifier permId = toPermissionId(permissionNode);
        if (SOURCE_CHECK_HANDLE == null && permId != null) {
            if (fallbackOpLevel <= 0) {
                return PermissionPredicates.require(permId, true);
            }
            return PermissionPredicates.require(permId, toPermissionLevel(fallbackOpLevel));
        }
        return PermissionPredicates.custom(ctx -> {
            CommandSourceStack src = ctx.get(PermissionContext.COMMAND_SOURCE_STACK);
            if (src != null) {
                return check(src, permissionNode, fallbackOpLevel);
            }
            return checkContextNode(ctx, permissionNode, fallbackOpLevel);
        }, fallbackOpLevel <= 0);
        //?} else {
        /*return source -> check(source, permissionNode, fallbackOpLevel);
        *///?}
    }

    /**
     * Builds a Brigadier {@code .requires(...)} predicate satisfied when any of the provided permission nodes pass.
     */
    public static Predicate<CommandSourceStack> anyCommandRequirement(
            String firstNode, int firstFallbackOp,
            String secondNode, int secondFallbackOp,
            String thirdNode, int thirdFallbackOp
    ) {
        //? if >=26.4 {
        boolean defaultAllowed = firstFallbackOp <= 0 || secondFallbackOp <= 0
                || (thirdNode != null && thirdFallbackOp <= 0);
        return PermissionPredicates.custom(ctx -> {
            CommandSourceStack src = ctx.get(PermissionContext.COMMAND_SOURCE_STACK);
            if (src != null) {
                return check(src, firstNode, firstFallbackOp)
                        || check(src, secondNode, secondFallbackOp)
                        || (thirdNode != null && check(src, thirdNode, thirdFallbackOp));
            }
            return checkContextNode(ctx, firstNode, firstFallbackOp)
                    || checkContextNode(ctx, secondNode, secondFallbackOp)
                    || (thirdNode != null && checkContextNode(ctx, thirdNode, thirdFallbackOp));
        }, defaultAllowed);
        //?} else {
        /*return source -> check(source, firstNode, firstFallbackOp)
                || check(source, secondNode, secondFallbackOp)
                || (thirdNode != null && check(source, thirdNode, thirdFallbackOp));
        *///?}
    }

    //? if >=26.4 {
    private static boolean checkContextNode(PermissionContext ctx, String node, int fallbackOpLevel) {
        Identifier permId = toPermissionId(node);
        if (permId == null) {
            return fallbackOpLevel <= 0;
        }
        return fallbackOpLevel <= 0
                ? ctx.checkPermission(permId, true)
                : ctx.checkPermission(permId, toPermissionLevel(fallbackOpLevel));
    }
    //?}

    /**
     * Checks if the given command source possesses the requested permission node.
     *
     * @param source command source stack
     * @param permissionNode permission node key
     * @param fallbackOpLevel fallback OP permission level (0 = regular player, 2 = admin/cheat, 4 = server admin)
     * @return true if permission granted; false otherwise
     */
    public static boolean check(CommandSourceStack source, String permissionNode, int fallbackOpLevel) {
        if (source == null) {
            return false;
        }

        if (SOURCE_CHECK_HANDLE != null) {
            try {
                return (boolean) SOURCE_CHECK_HANDLE.invokeExact(source, permissionNode, fallbackOpLevel);
            } catch (Throwable ignored) {
                // Fall back to vanilla check on invocation error
            }
        }

        try {
            PermissionLevel requiredLevel = toPermissionLevel(fallbackOpLevel);
            Identifier permId = toPermissionId(permissionNode);
            if (permId != null) {
                return source.checkPermission(permId, requiredLevel);
            }
        } catch (Throwable ignored) {
            // PermissionContextOwner mixin not present in standalone unit tests
        }

        if (fallbackOpLevel <= 0) {
            return true;
        }

        try {
            PermissionSet perms = source.permissions();
            return perms != null && perms.hasPermission(new Permission.HasCommandLevel(toPermissionLevel(fallbackOpLevel)));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Checks if the given command source possesses the requested permission node with default OP level 0.
     *
     * @param source command source stack
     * @param permissionNode permission node key
     * @return true if permission granted; false otherwise
     */
    public static boolean check(CommandSourceStack source, String permissionNode) {
        return check(source, permissionNode, 0);
    }

    /**
     * Checks if the given player possesses the requested permission node.
     *
     * @param player player entity
     * @param permissionNode permission node key
     * @param fallbackOpLevel fallback OP permission level
     * @return true if permission granted; false otherwise
     */
    public static boolean check(Player player, String permissionNode, int fallbackOpLevel) {
        if (player == null) {
            return false;
        }

        if (ENTITY_CHECK_HANDLE != null) {
            try {
                return (boolean) ENTITY_CHECK_HANDLE.invokeExact((Entity) player, permissionNode, fallbackOpLevel);
            } catch (Throwable ignored) {
                // Fall back to vanilla check
            }
        }

        try {
            PermissionLevel requiredLevel = toPermissionLevel(fallbackOpLevel);
            Identifier permId = toPermissionId(permissionNode);
            if (permId != null) {
                return player.checkPermission(permId, requiredLevel);
            }
        } catch (Throwable ignored) {
            // Mixin not active in test environment
        }

        if (fallbackOpLevel <= 0) {
            return true;
        }

        try {
            PermissionSet perms = player.permissions();
            return perms != null && perms.hasPermission(new Permission.HasCommandLevel(toPermissionLevel(fallbackOpLevel)));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Checks if the given player possesses the requested permission node with default OP level 0.
     *
     * @param player player entity
     * @param permissionNode permission node key
     * @return true if permission granted; false otherwise
     */
    public static boolean check(Player player, String permissionNode) {
        return check(player, permissionNode, 0);
    }
}
