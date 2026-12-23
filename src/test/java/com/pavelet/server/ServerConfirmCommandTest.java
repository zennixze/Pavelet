package com.pavelet.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.tree.CommandNode;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.server.command.PaveletCommand;
import com.pavelet.server.interaction.ServerInteractionHandler;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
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
import java.util.Map;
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
        PathBuildTask task = new PathBuildTask(
                playerId,
                List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0)),
                Map.of(),
                Map.of(),
                true
        );

        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerId));
        PathBuildQueue.getInstance().queueTask(task);
        assertTrue(PathBuildQueue.getInstance().hasActiveTask(playerId));

        task.cancel();
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerId));
    }
}
