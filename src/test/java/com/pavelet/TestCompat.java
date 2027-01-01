package com.pavelet;

//? if >=26.4 {
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
//?}
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
//? if <26.4 {
/*import net.minecraft.core.RegistryAccess;
*///?}
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
//? if >=26.4 {
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;
//?}

/**
 * Shared test compatibility helpers for unit tests across Minecraft 26.1–26.4.
 */
public final class TestCompat {

    private TestCompat() {
        // Utility class
    }

    public static CommandBuildContext createCommandBuildContext() {
        //? if >=26.4 {
        return CommandBuildContext.simple(FeatureFlags.VANILLA_SET);
        //?} else {
        /*return CommandBuildContext.simple(RegistryAccess.EMPTY, FeatureFlags.VANILLA_SET);
        *///?}
    }

    //? if >=26.4 {
    private static final class TestCommandSourceStack extends CommandSourceStack implements SuggestionContext {
        private final PermissionLevel resolvedLevel;
        private final UUID testUuid;

        private TestCommandSourceStack(PermissionSet permissions, String name, PermissionLevel resolvedLevel) {
            super(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, permissions, Component.literal(name), null);
            this.resolvedLevel = resolvedLevel;
            this.testUuid = UUID.nameUUIDFromBytes(name.getBytes());
        }

        @Override
        public PermissionContext getPermissionContext() {
            return PermissionContext.create(this.testUuid, PermissionContext.Type.SYSTEM, this.resolvedLevel)
                    .set(PermissionContext.COMMAND_SOURCE_STACK, this);
        }

        @Override public Collection<String> onlinePlayerNames() { return List.of(); }
        @Override public Collection<String> allTeams() { return List.of(); }
        @Override public Stream<Identifier> availableSounds() { return Stream.empty(); }
        @Override public Stream<Identifier> availablePostEffects() { return Stream.empty(); }
        @Override public MinecraftServer server() { return null; }
        @Override public Level level() { return null; }
        @Override public Set<ResourceKey<Level>> levels() { return Set.of(); }
        @Override public Entity entity() { return null; }
        @Override public Vec3 position() { return Vec3.ZERO; }
        @Override public HolderLookup.Provider holderLookups() { return RegistryAccess.EMPTY; }
        @Override public CompletableFuture<Suggestions> suggestObjectiveNames(CommandContext<?> ctx, SuggestionsBuilder b) { return b.buildFuture(); }
        @Override public CompletableFuture<Suggestions> customSuggestion(CommandContext<?> ctx) { return Suggestions.empty(); }
        @Override public <E> CompletableFuture<Suggestions> suggestRegistryElements(CommandContext<?> ctx, ResourceKey<? extends Registry<? extends E>> key, ElementSuggestionType type, SuggestionsBuilder b, Predicate<E> filter) { return b.buildFuture(); }
    }
    //?}

    public static CommandSourceStack createCommandSource(PermissionSet permissions, String name) {
        //? if >=26.4 {
        return new TestCommandSourceStack(permissions, name, resolvePermissionLevel(permissions));
        //?} elif >=26.3 {
        /*return new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                permissions,
                Component.literal(name),
                null
        );
        *///?} else {
        /*return new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                permissions,
                name,
                Component.literal(name),
                null,
                null
        );
        *///?}
    }

    //? if >=26.4 {
    private static PermissionLevel resolvePermissionLevel(PermissionSet permissions) {
        if (permissions == null) {
            return PermissionLevel.ALL;
        }
        if (permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.OWNERS))) {
            return PermissionLevel.OWNERS;
        }
        if (permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.ADMINS))) {
            return PermissionLevel.ADMINS;
        }
        if (permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS))) {
            return PermissionLevel.GAMEMASTERS;
        }
        if (permissions.hasPermission(new Permission.HasCommandLevel(PermissionLevel.MODERATORS))) {
            return PermissionLevel.MODERATORS;
        }
        return PermissionLevel.ALL;
    }
    //?}

    public static FabricClientCommandSource createClientCommandSource() {
        return (FabricClientCommandSource) Proxy.newProxyInstance(
                FabricClientCommandSource.class.getClassLoader(),
                new Class<?>[]{FabricClientCommandSource.class},
                (proxy, method, args) -> {
                    Class<?> returnType = method.getReturnType();
                    if (returnType == boolean.class) {
                        return false;
                    }
                    if (returnType == int.class) {
                        return 0;
                    }
                    return null;
                }
        );
    }

    public static List<Component> flattenComponent(Component root) {
        List<Component> result = new ArrayList<>();
        collectComponents(root, result);
        return result;
    }

    private static void collectComponents(Component component, List<Component> out) {
        if (component == null) {
            return;
        }
        out.add(component);
        for (Component sibling : component.getSiblings()) {
            collectComponents(sibling, out);
        }
    }
}
