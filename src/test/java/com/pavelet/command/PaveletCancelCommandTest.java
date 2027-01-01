package com.pavelet.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.tree.CommandNode;
import com.pavelet.TestCompat;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.command.PaveletCommand;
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

class PaveletCancelCommandTest {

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
    @DisplayName("PathBuildQueue should cancel and remove active task on cancel request")
    void testCancelTask() {
        UUID playerId = UUID.randomUUID();
        PathBuildTask task = PathBuildTask.builder(playerId)
                .positions(List.of(new BlockPos(0, 60, 0), new BlockPos(1, 60, 0)))
                .creative(true)
                .build();

        PathBuildQueue.getInstance().queueTask(task);
        assertTrue(PathBuildQueue.getInstance().hasActiveTask(playerId));

        boolean cancelled = PathBuildQueue.getInstance().cancelTask(playerId);
        assertTrue(cancelled);
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerId));
        assertTrue(task.isCancelled());
    }

    @Test
    @DisplayName("Cancel subcommand is registered in pavelet and pvl command hierarchies")
    void testCancelCommandRegistration() {
        CommandNode<CommandSourceStack> paveletNode = dispatcher.getRoot().getChild("pavelet");
        assertNotNull(paveletNode);
        assertNotNull(paveletNode.getChild("cancel"));

        ParseResults<CommandSourceStack> parsePavelet = dispatcher.parse("pavelet cancel", adminSource);
        assertTrue(parsePavelet.getExceptions().isEmpty());

        ParseResults<CommandSourceStack> parsePvl = dispatcher.parse("pvl cancel", adminSource);
        assertTrue(parsePvl.getExceptions().isEmpty());
    }
}
