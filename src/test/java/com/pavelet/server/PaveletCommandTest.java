package com.pavelet.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.CommandNode;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.command.PaveletCommand;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletCommandTest {

    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack adminSource;
    private CommandSourceStack userSource;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PathPresetManager.init();
    }

    @BeforeEach
    void setup() {
        dispatcher = new CommandDispatcher<>();
        CommandBuildContext buildContext = CommandBuildContext.simple(RegistryAccess.EMPTY, FeatureFlags.VANILLA_SET);
        PaveletCommand.register(dispatcher, buildContext, Commands.CommandSelection.ALL);

        adminSource = new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                PermissionSet.ALL_PERMISSIONS,
                "Admin",
                Component.literal("Admin"),
                null,
                null
        );

        userSource = new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                PermissionSet.NO_PERMISSIONS,
                "Player",
                Component.literal("Player"),
                null,
                null
        );
    }

    @Test
    @DisplayName("Registers root literal 'pavelet' and alias 'pvl' redirecting to root")
    void testRootRegistrationAndAlias() {
        CommandNode<CommandSourceStack> paveletNode = dispatcher.getRoot().getChild("pavelet");
        CommandNode<CommandSourceStack> pvlNode = dispatcher.getRoot().getChild("pvl");

        assertThat(paveletNode).isNotNull();
        assertThat(pvlNode).isNotNull();
        assertThat(pvlNode.getRedirect()).isEqualTo(paveletNode);
    }

    @Test
    @DisplayName("Root command contains all expected subcommands")
    void testSubcommandsPresent() {
        CommandNode<CommandSourceStack> paveletNode = dispatcher.getRoot().getChild("pavelet");

        assertThat(paveletNode.getChild("toggle")).isNotNull();
        assertThat(paveletNode.getChild("on")).isNotNull();
        assertThat(paveletNode.getChild("off")).isNotNull();
        assertThat(paveletNode.getChild("preset")).isNotNull();
        assertThat(paveletNode.getChild("radius")).isNotNull();
        assertThat(paveletNode.getChild("tool")).isNotNull();
        assertThat(paveletNode.getChild("undo")).isNotNull();
        assertThat(paveletNode.getChild("cancel")).isNotNull();
        assertThat(paveletNode.getChild("confirm")).isNotNull();
        assertThat(paveletNode.getChild("clear")).isNotNull();
        assertThat(paveletNode.getChild("config")).isNotNull();
        assertThat(paveletNode.getChild("status")).isNotNull();
        assertThat(paveletNode.getChild("help")).isNotNull();
        assertThat(paveletNode.getChild("menu")).isNotNull();
        assertThat(paveletNode.getChild("reload")).isNotNull();
    }

    @Test
    @DisplayName("Tool subcommand contains hand, reset, and item child nodes")
    void testToolSubcommands() {
        CommandNode<CommandSourceStack> paveletNode = dispatcher.getRoot().getChild("pavelet");
        CommandNode<CommandSourceStack> toolNode = paveletNode.getChild("tool");

        assertThat(toolNode).isNotNull();
        assertThat(toolNode.getChild("hand")).isNotNull();
        assertThat(toolNode.getChild("reset")).isNotNull();
        assertThat(toolNode.getChild("item")).isNotNull();
    }

    @Test
    @DisplayName("Preset argument tab-completion suggests registered presets")
    void testPresetSuggestions() throws Exception {
        ParseResults<CommandSourceStack> parse = dispatcher.parse("pavelet preset ", adminSource);
        CompletableFuture<Suggestions> suggestionsFuture = dispatcher.getCompletionSuggestions(parse);
        Suggestions suggestions = suggestionsFuture.get();

        List<String> list = suggestions.getList().stream().map(s -> s.getText()).toList();
        for (Identifier presetId : PathPresetManager.getAllPresetIds()) {
            assertThat(list).contains(presetId.toString());
        }
    }

    @Test
    @DisplayName("Tool item argument tab-completion suggests items")
    void testToolSuggestions() throws Exception {
        ParseResults<CommandSourceStack> parse = dispatcher.parse("pavelet tool ", adminSource);
        CompletableFuture<Suggestions> suggestionsFuture = dispatcher.getCompletionSuggestions(parse);
        Suggestions suggestions = suggestionsFuture.get();

        List<String> list = suggestions.getList().stream().map(s -> s.getText()).toList();
        assertThat(list).contains("hand", "reset", "minecraft:wooden_shovel");
    }

    @Test
    @DisplayName("Parses valid commands without syntax errors")
    void testParseValidCommands() {
        assertThat(dispatcher.parse("pavelet toggle", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet on", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet off", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet preset pavelet:rustic_dirt_path", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet radius 3", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet tool hand", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet tool reset", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet tool minecraft:wooden_shovel", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet undo", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet undo waypoint", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet undo path", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet redo", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet redo waypoint", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet redo path", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet cancel", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet clear", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet config", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet status", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet help", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pvl help", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet menu", adminSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pvl menu", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet reload", adminSource).getExceptions()).isEmpty();
    }

    @Test
    @DisplayName("Alias 'pvl' parses and routes commands equivalently to 'pavelet'")
    void testAliasParsing() {
        ParseResults<CommandSourceStack> parsePvl = dispatcher.parse("pvl toggle", adminSource);
        ParseResults<CommandSourceStack> parsePavelet = dispatcher.parse("pavelet toggle", adminSource);

        assertThat(parsePvl.getExceptions()).isEmpty();
        assertThat(parsePavelet.getExceptions()).isEmpty();
        assertThat(parsePvl.getContext().getNodes()).isNotEmpty();
    }

    @Test
    @DisplayName("Admin reload subcommand is protected by permission check")
    void testReloadPermissionRequirement() {
        ParseResults<CommandSourceStack> adminParse = dispatcher.parse("pavelet reload", adminSource);
        assertThat(adminParse.getReader().canRead()).isFalse();
        assertThat(adminParse.getContext().getNodes().stream().anyMatch(n -> n.getNode().getName().equals("reload"))).isTrue();

        ParseResults<CommandSourceStack> userParse = dispatcher.parse("pavelet reload", userSource);
        assertThat(userParse.getContext().getNodes().stream().noneMatch(n -> n.getNode().getName().equals("reload"))).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> dispatcher.execute("pavelet reload", userSource))
                .isInstanceOf(com.mojang.brigadier.exceptions.CommandSyntaxException.class);
    }

    @Test
    @DisplayName("Non-player source safely handles player-only commands and executes reload")
    void testExecutionFromNonPlayerSource() throws Exception {
        int reloadResult = dispatcher.execute("pavelet reload", adminSource);
        assertThat(reloadResult).isEqualTo(1);

        int toggleResult = dispatcher.execute("pavelet toggle", adminSource);
        assertThat(toggleResult).isEqualTo(0);

        int cancelResult = dispatcher.execute("pavelet cancel", adminSource);
        assertThat(cancelResult).isEqualTo(0);

        int configResult = dispatcher.execute("pavelet config", adminSource);
        assertThat(configResult).isEqualTo(0);

        int helpResult = dispatcher.execute("pavelet help", adminSource);
        assertThat(helpResult).isEqualTo(1);

        int menuResult = dispatcher.execute("pavelet menu", adminSource);
        assertThat(menuResult).isEqualTo(1);
    }

    @Test
    @DisplayName("Admin config defaultTool subcommand is protected by permission check and updates server default")
    void testConfigDefaultTool() throws Exception {
        String prev = com.pavelet.config.PaveletConfig.getInstance().defaultTool;
        try {
            ParseResults<CommandSourceStack> adminParse = dispatcher.parse("pavelet config defaultTool minecraft:iron_shovel", adminSource);
            assertThat(adminParse.getExceptions()).isEmpty();

            ParseResults<CommandSourceStack> userParse = dispatcher.parse("pavelet config defaultTool minecraft:iron_shovel", userSource);
            assertThat(userParse.getContext().getNodes().stream().noneMatch(n -> n.getNode().getName().equals("defaultTool"))).isTrue();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> dispatcher.execute("pavelet config defaultTool minecraft:iron_shovel", userSource))
                    .isInstanceOf(com.mojang.brigadier.exceptions.CommandSyntaxException.class);

            int result = dispatcher.execute("pavelet config defaultTool minecraft:iron_shovel", adminSource);
            assertThat(result).isEqualTo(1);
            assertThat(com.pavelet.config.PaveletConfig.getInstance().defaultTool).isEqualTo("minecraft:iron_shovel");
        } finally {
            com.pavelet.config.PaveletConfig.getInstance().defaultTool = prev;
            com.pavelet.config.PaveletConfig.save();
        }
    }

    @Test
    @DisplayName("Admin reload preserves active player waypoint sessions")
    void testReloadPreservesActiveWaypointSessions() throws Exception {
        java.util.UUID playerId = java.util.UUID.randomUUID();
        var session = com.pavelet.server.session.ServerWaypointSession.getSession(playerId);
        try {
            session.clearWaypoints();
            session.addWaypointWithStatus(new net.minecraft.core.BlockPos(0, 64, 0));
            session.addWaypointWithStatus(new net.minecraft.core.BlockPos(10, 64, 0));
            assertThat(session.size()).isEqualTo(2);

            int result = dispatcher.execute("pavelet reload", adminSource);
            assertThat(result).isEqualTo(1);
            assertThat(com.pavelet.server.session.ServerWaypointSession.getSession(playerId).size()).isEqualTo(2);
        } finally {
            com.pavelet.server.session.ServerWaypointSession.removeSession(playerId);
        }
    }

    @Test
    @DisplayName("Waypoint subcommands remain accessible to regular players with OP 0 fallback")
    void testWaypointSubcommandsDefaultPlayerAccess() {
        assertThat(dispatcher.parse("pavelet confirm", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet undo", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet redo", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet clear", userSource).getExceptions()).isEmpty();
        assertThat(dispatcher.parse("pavelet cancel", userSource).getExceptions()).isEmpty();
    }

    @Test
    @DisplayName("Bare alias '/pvl' parses without errors and executes safely")
    void testBarePvlAliasExecutes() throws Exception {
        ParseResults<CommandSourceStack> barePvl = dispatcher.parse("pvl", adminSource);
        assertThat(barePvl.getExceptions()).isEmpty();
        assertThat(barePvl.getReader().canRead()).isFalse();

        // Non-player source executes toggle safely and returns 0
        assertThat(dispatcher.execute("pvl", adminSource)).isEqualTo(0);
    }

    @Test
    @DisplayName("Admin config defaultTool rejects minecraft:air and preserves previous default")
    void testConfigDefaultToolRejectsAir() throws Exception {
        String prev = com.pavelet.config.PaveletConfig.getInstance().defaultTool;
        try {
            int res = dispatcher.execute("pavelet config defaultTool minecraft:air", adminSource);
            assertThat(res).isEqualTo(0);
            assertThat(com.pavelet.config.PaveletConfig.getInstance().defaultTool).isEqualTo(prev);
        } finally {
            com.pavelet.config.PaveletConfig.getInstance().defaultTool = prev;
            com.pavelet.config.PaveletConfig.save();
        }
    }
}
