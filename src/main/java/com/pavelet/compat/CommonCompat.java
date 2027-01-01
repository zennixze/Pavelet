package com.pavelet.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
//? if >=26.4 {
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
//?} else {
/*import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.SharedSuggestionProvider;
*///?}
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
//? if >=26.3 {
import net.minecraft.util.Prediction;
//?}
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Small version-compatibility bridge for common (client + server) Minecraft APIs across 26.1–26.4.
 */
public final class CommonCompat {

    private CommonCompat() {
        // Utility class
    }

    public static ArgumentType<Integer> integerArgument(int min, int max) {
        //? if >=26.4 {
        return IntegerArgument.integer(min, max);
        //?} else {
        /*return IntegerArgumentType.integer(min, max);
        *///?}
    }

    public static <S> SuggestionProvider<S> customSuggestions(
            Function<SuggestionsBuilder, CompletableFuture<Suggestions>> provider
    ) {
        //? if >=26.4 {
        ServerOnlyCustomSuggestion custom = new ServerOnlyCustomSuggestion() {
            @Override
            public CompletableFuture<Suggestions> generate(
                    CommandContext<? extends SuggestionContext> ctx,
                    SuggestionsBuilder builder
            ) {
                return provider.apply(builder);
            }

            @Override
            public CompletableFuture<Suggestions> generate(
                    MinecraftServer server,
                    CommandContext<? extends SuggestionContext> ctx,
                    SuggestionsBuilder builder
            ) {
                return provider.apply(builder);
            }
        };
        return custom.toBrigadier();
        //?} else {
        /*return (ctx, builder) -> provider.apply(builder);
        *///?}
    }

    public static CompletableFuture<Suggestions> suggestResource(
            Iterable<Identifier> resources,
            SuggestionsBuilder builder
    ) {
        //? if >=26.4 {
        return SuggestionContext.suggestResource(resources, builder);
        //?} else {
        /*return SharedSuggestionProvider.suggestResource(resources, builder);
        *///?}
    }

    public static CompletableFuture<Suggestions> suggest(
            Iterable<String> candidates,
            SuggestionsBuilder builder
    ) {
        //? if >=26.4 {
        return SuggestionContext.suggest(candidates, builder);
        //?} else {
        /*return SharedSuggestionProvider.suggest(candidates, builder);
        *///?}
    }

    public static int getContainerSlotCount(ItemContainerContents containerContents, int minSlots) {
        if (containerContents == null) {
            return minSlots;
        }
        //? if >=26.3 {
        return Math.max(minSlots, containerContents.size());
        //?} else {
        /*return Math.max(minSlots, (int) containerContents.allItemsCopyStream().count());
        *///?}
    }

    public static void dropOverflowStack(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) {
            return;
        }
        //? if >=26.3 {
        player.drop(stack, false, Prediction.SERVER_ONLY);
        //?} else {
        /*player.drop(stack, false);
        *///?}
    }

    public static boolean blocksMotion(BlockState state, Level level, BlockPos pos) {
        if (state == null || state.isAir()) {
            return false;
        }
        //? if >=26.3 {
        return !state.getCollisionShape(level, pos).isEmpty();
        //?} else {
        /*return state.blocksMotion();
        *///?}
    }
}
