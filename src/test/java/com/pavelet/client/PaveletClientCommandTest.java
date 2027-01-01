package com.pavelet.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.pavelet.TestCompat;
import com.pavelet.client.command.PaveletClientCommand;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaveletClientCommandTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @DisplayName("On Pavelet servers, client dispatcher disables /pvl & /pavelet roots so every server command falls through cleanly")
    void testPaveletServerFallthroughWithoutShadowing() {
        AtomicBoolean vanillaFallback = new AtomicBoolean(false);
        CommandDispatcher<FabricClientCommandSource> dispatcher = new CommandDispatcher<>();
        PaveletClientCommand.registerCommands(dispatcher, vanillaFallback::get);

        // On Pavelet servers, EVERY /pvl and /pavelet command MUST throw dispatcherUnknownCommand on the
        // client dispatcher so Fabric's ClientCommandInternals forwards them cleanly without shadowing!
        String[] serverCommands = {
                "pvl",
                "pavelet",
                "pvl menu",
                "pvl help",
                "pvl toggle",
                "pvl confirm",
                "pvl cancel",
                "pvl reload",
                "pvl status",
                "pvl clear",
                "pvl preset pavelet:rustic_dirt_path",
                "pvl radius 3",
                "pvl tool hand"
        };
        for (String cmd : serverCommands) {
            assertThatThrownBy(() -> dispatcher.execute(cmd, null))
                    .as("Command '%s' on Pavelet server must throw dispatcherUnknownCommand for clean server fallthrough", cmd)
                    .isInstanceOf(CommandSyntaxException.class)
                    .extracting(e -> ((CommandSyntaxException) e).getType())
                    .isSameAs(CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand());
        }
    }

    @Test
    @DisplayName("isOpenMenuCommand matches /pvl menu and /pavelet menu cleanly without false positives")
    void testIsOpenMenuCommandMatcher() {
        assertThat(PaveletClientCommand.isOpenMenuCommand("pvl menu")).isTrue();
        assertThat(PaveletClientCommand.isOpenMenuCommand("/pvl menu")).isTrue();
        assertThat(PaveletClientCommand.isOpenMenuCommand("  pavelet   menu  ")).isTrue();
        assertThat(PaveletClientCommand.isOpenMenuCommand("/PVL MENU")).isTrue();

        assertThat(PaveletClientCommand.isOpenMenuCommand(null)).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("")).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("pvl")).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("pvl help")).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("pvl menu extra")).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("pvl toggle")).isFalse();
        assertThat(PaveletClientCommand.isOpenMenuCommand("other menu")).isFalse();
    }

    @Test
    @DisplayName("On vanilla servers (Blueprint Mode), local fallback commands parse cleanly on both /pvl and /pavelet")
    void testVanillaServerBlueprintFallbackCommandsParse() {
        AtomicBoolean vanillaFallback = new AtomicBoolean(true);
        CommandDispatcher<FabricClientCommandSource> dispatcher = new CommandDispatcher<>();
        PaveletClientCommand.registerCommands(dispatcher, vanillaFallback::get);

        String[] blueprintCommands = {
                "pvl",
                "pavelet",
                "pvl menu",
                "pvl help",
                "pvl toggle",
                "pvl on",
                "pvl off",
                "pvl clear",
                "pvl undo",
                "pvl undo waypoint",
                "pvl redo",
                "pvl redo waypoint",
                "pvl preset pavelet:rustic_dirt_path",
                "pvl radius 4",
                "pvl tool",
                "pvl tool hand",
                "pvl tool reset",
                "pvl tool minecraft:wooden_shovel",
                "pvl status",
                "pvl config",
                "pavelet clear",
                "pavelet radius 2"
        };
        for (String cmd : blueprintCommands) {
            var parse = dispatcher.parse(cmd, null);
            assertThat(parse.getExceptions())
                    .as("Blueprint fallback command '%s' must parse with zero errors", cmd)
                    .isEmpty();
            assertThat(parse.getContext().getCommand())
                    .as("Blueprint fallback command '%s' must resolve to an executable command", cmd)
                    .isNotNull();
        }

        // Verify zero Brigadier ambiguities so ClientCommandInternals never logs console warnings on join
        List<String> ambiguities = new ArrayList<>();
        dispatcher.findAmbiguities((parent, child, sibling, inputs) ->
                ambiguities.add(parent.getName() + " -> " + child.getName() + " vs " + sibling.getName() + " " + inputs));
        assertThat(ambiguities)
                .as("Client command tree must have zero Brigadier ambiguities")
                .isEmpty();

        // Verify /pvl tool suggestions include hand, reset, and item IDs
        var toolSuggestions = dispatcher.getCompletionSuggestions(
                dispatcher.parse("pvl tool ", TestCompat.createClientCommandSource())).join();
        var suggestedTexts = toolSuggestions.getList().stream().map(Suggestion::getText).toList();
        assertThat(suggestedTexts).contains("hand", "reset", "minecraft:wooden_shovel");
    }

    @Test
    @DisplayName("buildHelpMessage includes controls, menu shortcut key, and clickable /pvl menu button")
    void testBuildHelpMessage() {
        Component fullHelp = PaveletClientCommand.buildHelpMessage("K", false);
        assertThat(fullHelp.getString())
                .contains("Pavelet Quick Guide")
                .contains("[K]")
                .contains("/pvl")
                .contains("confirm");

        boolean hasMenuClick = fullHelp.getSiblings().stream()
                .map(c -> c.getStyle().getClickEvent())
                .anyMatch(ev -> ev instanceof ClickEvent.RunCommand rc && "/pvl menu".equals(rc.command()));
        assertThat(hasMenuClick).as("Help output must include clickable /pvl menu button").isTrue();

        Component blueprintHelp = PaveletClientCommand.buildHelpMessage(null, true);
        assertThat(blueprintHelp.getString())
                .contains("[/pvl menu]")
                .contains("Blueprint Commands");
    }
}
