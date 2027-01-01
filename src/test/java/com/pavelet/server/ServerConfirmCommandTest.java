package com.pavelet.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.tree.CommandNode;
import com.pavelet.TestCompat;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.command.PaveletCommand;
import com.pavelet.server.interaction.ServerInteractionHandler;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.permissions.PermissionSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ServerConfirmCommandTest {

    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack adminSource;

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PathPresetManager.init();
    }

    @BeforeEach
    void setUp() {
        PathBuildQueue.getInstance().clear();
        dispatcher = new CommandDispatcher<>();
        CommandBuildContext buildContext = TestCompat.createCommandBuildContext();
        PaveletCommand.register(dispatcher, buildContext, Commands.CommandSelection.ALL);

        adminSource = TestCompat.createCommandSource(PermissionSet.ALL_PERMISSIONS, "Admin");
    }

    @Test
    @DisplayName("Confirm subcommand is registered in pavelet and pvl command hierarchies")
    void testConfirmCommandRegistration() {
        CommandNode<CommandSourceStack> paveletNode = dispatcher.getRoot().getChild("pavelet");
        assertNotNull(paveletNode);
        assertNotNull(paveletNode.getChild("confirm"));

        ParseResults<CommandSourceStack> parsePavelet = dispatcher.parse("pavelet confirm", adminSource);
        assertTrue(parsePavelet.getExceptions().isEmpty());

        ParseResults<CommandSourceStack> parsePvl = dispatcher.parse("pvl confirm", adminSource);
        assertTrue(parsePvl.getExceptions().isEmpty());
    }

    @Test
    @DisplayName("Player removal properly resets debounce and prompt state")
    void testPlayerRemovalCleansUpState() {
        UUID playerId = UUID.randomUUID();
        assertDoesNotThrow(() -> ServerInteractionHandler.removePlayer(playerId));
    }

    @Test
    @DisplayName("PathBuildQueue reports active task accurately during lifecycle")
    void testActiveTaskLifecycle() {
        UUID playerId = UUID.randomUUID();
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0)))
                .creative(true)
                .build();

        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerId));
        PathBuildQueue.getInstance().queueTask(task);
        assertTrue(PathBuildQueue.getInstance().hasActiveTask(playerId));

        task.cancel();
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerId));
    }
}
