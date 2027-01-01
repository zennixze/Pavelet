package com.pavelet.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.client.input.PaveletKeyBindings;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.render.TexturedGhostBlockRenderer;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.economy.InventoryValidator;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.pavelet.gametest.GameTestSupport.*;

/**
 * Automates Session B (Creative: S-04 to S-06) and Session C (Survival: S-07 to S-10)
 * against a live Minecraft client and integrated server.
 */
public final class CreativeAndSurvivalGameTests {

    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-gametest-play");

    private CreativeAndSurvivalGameTests() {}

    public static void runCreativeAndSurvivalSuites(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] === Starting Session B: Creative Gameplay ===");
        testCreativeInteractionsScrollAndUndoRedo(context, server, connection, groundY);
        LOGGER.info("[Pavelet GameTest] === Session B PASSED ===");

        LOGGER.info("[Pavelet GameTest] === Starting Session C: Survival Gameplay ===");
        testSurvivalHudMaterialsAndProgressiveGuide(context, server, connection, groundY);
        testSurvivalPauseRestockAndCancel(context, server, connection, groundY);
        testSurvivalToolBreakReplacementAndExhaustion(context, server, connection, groundY);
        LOGGER.info("[Pavelet GameTest] === Session C PASSED ===");
    }

    /**
     * S-04, S-05, S-06: Waypoint plotting (no grass flattening, off-hand precedence, TOO_CLOSE),
     * Shift+RMB air undo, Shift+LMB toggle OFF (no block break), 3D gizmos (1st person & F5),
     * Shift+Scroll / R+Scroll + ChatScreen scroll protection, multi-level Creative undo/redo over flora.
     */
    private static void testCreativeInteractionsScrollAndUndoRedo(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int groundY
    ) {
        prepareGrassArena(server, -24, 30, -24, 24, groundY);
        server.runCommand("gamemode creative @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl on");
        runPlayerCommand(server, "pvl preset pavelet:rustic_dirt_path");
        runPlayerCommand(server, "pvl radius 2");
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            player.getInventory().setSelectedSlot(0);
        });
        syncPackets(connection);
        context.waitTicks(3);

        // S-04: Real right-click waypoint placement without flattening grass or raising off-hand shield
        BlockPos wp1 = new BlockPos(2, groundY, 0);
        teleportPlayerAndAim(context, server, connection, 0.5, groundY + 1, 0.5, wp1);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        syncPackets(connection);
        context.waitTicks(2);

        assertEquals(1, ClientWaypointSession.getInstance().size(), "RMB must add waypoint #1");
        BlockState wp1State = server.computeOnServer(s -> s.overworld().getBlockState(wp1));
        assertTrue(wp1State.is(Blocks.GRASS_BLOCK), "Waypoint placement must not flatten grass into dirt_path");
        boolean usingShield = context.computeOnClient(c -> c.player.isUsingItem());
        assertFalse(usingShield, "Off-hand Shield must not activate when placing waypoint");

        // TOO_CLOSE (< 1.5 blocks) must be rejected
        BlockPos tooClose = new BlockPos(2, groundY, 1);
        lookAtBlockTop(context, tooClose);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        syncPackets(connection);
        context.waitTicks(2);
        assertEquals(1, ClientWaypointSession.getInstance().size(), "Waypoint < 1.5 blocks away must be rejected");
        assertContains(getHudOverlayText(context), "too close", "TOO_CLOSE rejection must show HUD error");

        // Add waypoint #2 at valid distance
        BlockPos wp2 = new BlockPos(2, groundY, 3);
        lookAtBlockTop(context, wp2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        syncPackets(connection);
        context.waitTicks(2);
        assertEquals(2, ClientWaypointSession.getInstance().size(), "Valid RMB must add waypoint #2");

        // Shift + RMB in air -> Undo waypoint #2
        context.getInput().lookAt(0f, -80f);
        context.waitTicks(2);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        syncPackets(connection);
        context.waitTicks(2);
        assertEquals(1, ClientWaypointSession.getInstance().size(), "Shift+RMB in air must undo waypoint #2");

        // Shift + LMB on ground -> Toggle OFF without breaking Creative grass block
        lookAtBlockTop(context, wp1);
        sleepWallClock(350);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().releaseShift();
        syncPackets(connection);
        context.waitTicks(2);
        boolean enabledAfterOff = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).enabled());
        assertFalse(enabledAfterOff, "Shift+LMB must toggle Pavelet OFF");
        assertTrue(server.computeOnServer(s -> s.overworld().getBlockState(wp1).is(Blocks.GRASS_BLOCK)),
                "Shift+LMB toggle must not break grass block in Creative");

        // Toggle back ON
        sleepWallClock(350);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.getInput().releaseShift();
        syncPackets(connection);
        context.waitTicks(2);
        assertTrue(context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).enabled()),
                "Second Shift+LMB must toggle Pavelet back ON");

        // S-05: Plot 3-waypoint curve and capture 1st-person & F5 3rd-person Gizmos screenshots
        runPlayerCommand(server, "pvl clear");
        syncPackets(connection);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 7.5, groundY, 3.5, new BlockPos(9, groundY, 3));
        placeWaypointByClick(context, server, connection, 14.5, groundY, 0.5, new BlockPos(16, groundY, 0));
        assertEquals(3, ClientWaypointSession.getInstance().size(), "Curve must have 3 active waypoints");

        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        });
        teleportPlayerAndAim(context, server, connection, -2.5, groundY + 3.5, 2.5, new BlockPos(9, groundY, 2));
        captureScreenshot(context, "07_creative_gizmos_first_person");
        int creativeGizmosFp = countFinalizedGizmoPrimitives(context);
        assertTrue(creativeGizmosFp >= 50,
                "Creative 1st-person frame must finalize 3D Gizmo primitives, got " + creativeGizmosFp);
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedBlockCount() >= 10,
                "Default Textured ghost style must submit textured ghost blocks, got "
                        + TexturedGhostBlockRenderer.getLastSubmittedBlockCount());
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedQuadCount() >= 10,
                "Default Textured ghost style must emit translucent block quads, got "
                        + TexturedGhostBlockRenderer.getLastSubmittedQuadCount());

        context.runOnClient(c -> c.options.setCameraType(CameraType.THIRD_PERSON_BACK));
        captureScreenshot(context, "08_creative_gizmos_f5_third_person");
        int creativeGizmosTp = countFinalizedGizmoPrimitives(context);
        assertTrue(creativeGizmosTp >= 50,
                "Creative F5 3rd-person frame must finalize 3D Gizmo primitives, got " + creativeGizmosTp);
        context.runOnClient(c -> c.options.setCameraType(CameraType.FIRST_PERSON));
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        });

        // S-03 (in-world): Verify Ghost Style cycling (Textured -> Tinted -> Wireframe), Ghost Opacity slider,
        // Boundary Rails OFF, Ghost Line OFF, Invert Scroll ON, & Tool change
        int[] gizmosInTextured = countFinalizedGizmoLinesAndQuads(context);
        assertEquals(0, gizmosInTextured[1],
                "In Textured ghost style, gizmos should only emit wireframe strokes (0 flat gizmo quads)");
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedQuadCount() > 0,
                "In Textured ghost style, TexturedGhostBlockRenderer must emit block texture quads");
        assertEquals(0, TexturedGhostBlockRenderer.getLastSubmittedTintedQuadCount(),
                "In Textured ghost style, shader-safe Tinted pass must submit 0 quads");

        // Switch Ghost Style: Textured -> Tinted & adjust opacity slider -> verify shader-safe Tinted pass active
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Visual");
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Tinted"), "Ghost Style must switch to Tinted");
        setSliderFraction(context, "Ghost Opacity", 0.77); // ~70%
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(2);

        captureScreenshot(context, "08a_visuals_tinted_style");
        int[] gizmosInTinted = countFinalizedGizmoLinesAndQuads(context);
        assertEquals(0, gizmosInTinted[1],
                "In shader-safe Tinted ghost style, gizmos must emit 0 debugFilledBox quads (BSL/Photon shader compat)");
        assertTrue(gizmosInTinted[0] > 0,
                "In Tinted ghost style, wireframe strokes and rails must still render");
        assertEquals(0, TexturedGhostBlockRenderer.getLastSubmittedBlockCount(),
                "In Tinted ghost style, Textured pass must submit 0 textured blocks");
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedTintedBlockCount() >= 10,
                "In Tinted ghost style, shader-safe entityTranslucent Tinted pass must submit tinted blocks, got "
                        + TexturedGhostBlockRenderer.getLastSubmittedTintedBlockCount());
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedTintedQuadCount() >= 10,
                "In Tinted ghost style, shader-safe entityTranslucent Tinted pass must emit tinted quads, got "
                        + TexturedGhostBlockRenderer.getLastSubmittedTintedQuadCount());

        // Switch Ghost Style: Tinted -> Wireframe + Boundary Rails OFF + Ghost Line OFF + Invert Scroll ON
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Visual");
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Wireframe"), "Ghost Style must switch to Wireframe");
        clickButtonContaining(context, "Show Boundary Rails:");
        clickButtonContaining(context, "Dynamic Next-Node Ghost Line:");
        clickButtonContaining(context, "Invert Scroll Direction:");
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(2);

        // Capture frame -> Wireframe style must emit 0 gizmo quads, 0 textured quads, AND 0 tinted quads while lines remain
        captureScreenshot(context, "08b_visuals_wireframe_only");
        int[] gizmosAfterToggle = countFinalizedGizmoLinesAndQuads(context);
        assertEquals(0, gizmosAfterToggle[1], "In Wireframe ghost style, finalized gizmos must emit 0 quads");
        assertEquals(0, TexturedGhostBlockRenderer.getLastSubmittedBlockCount(),
                "In Wireframe ghost style, Textured pass must submit 0 blocks");
        assertEquals(0, TexturedGhostBlockRenderer.getLastSubmittedTintedBlockCount(),
                "In Wireframe ghost style, Tinted pass must submit 0 blocks");
        assertTrue(gizmosAfterToggle[0] > 0, "In Wireframe ghost style, beacon/centerline/wireframe lines must still render");

        // Invert Scroll ON: R + Scroll UP must DECREASE radius (3 -> 2)
        runPlayerCommand(server, "pvl radius 3");
        syncPackets(connection);
        context.waitTicks(2);
        context.getInput().holdKey(PaveletKeyBindings.KEY_MODIFIER_RADIUS);
        context.waitTick();
        context.getInput().scroll(1.0);
        context.waitTick();
        context.getInput().releaseKey(PaveletKeyBindings.KEY_MODIFIER_RADIUS);
        syncPackets(connection);
        assertEquals(2, context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).radiusOverride()),
                "With Invert Scroll ON, R+Scroll up must decrease radius from 3 to 2");

        // Change Tool in Tab 3 Gameplay to minecraft:diamond_shovel -> Wooden Shovel stops plotting, Diamond Shovel plots
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Gameplay");
        context.runOnClient(client -> {
            List<EditBox> boxes = getEditBoxes(ClientCompat.getScreen(client));
            assertTrue(!boxes.isEmpty(), "Gameplay page 1/2 must contain Tool EditBox");
            boxes.get(0).setValue("minecraft:diamond_shovel");
        });
        context.waitTick();
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(2);

        runPlayerCommand(server, "pvl clear");
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_SHOVEL));
        });
        selectHotbarSlot(context, server, connection, 0);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        assertEquals(0, ClientWaypointSession.getInstance().size(),
                "Wooden Shovel must not activate Pavelet after Tool changed to diamond_shovel");

        selectHotbarSlot(context, server, connection, 1);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        assertEquals(1, ClientWaypointSession.getInstance().size(),
                "Diamond Shovel must activate Pavelet after Tool changed to diamond_shovel");

        // Restore Visuals & Tool defaults cleanly via GUI
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Visual");
        clickButtonContaining(context, "Ghost Style:");
        assertTrue(screenContainsText(context, "Ghost Style: Textured"), "Ghost Style must cycle back to Textured");
        setSliderFraction(context, "Ghost Opacity", 0.54); // 55%
        clickButtonContaining(context, "Show Boundary Rails:");
        clickButtonContaining(context, "Dynamic Next-Node Ghost Line:");
        clickButtonContaining(context, "Invert Scroll Direction:");
        clickButtonContaining(context, "Gameplay");
        context.runOnClient(client -> {
            List<EditBox> boxes = getEditBoxes(ClientCompat.getScreen(client));
            boxes.get(0).setValue("minecraft:wooden_shovel");
        });
        context.waitTick();
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        selectHotbarSlot(context, server, connection, 0);
        runPlayerCommand(server, "pvl clear");
        syncPackets(connection);
        context.waitTicks(2);

        // S-06: Shift+Scroll (preset), R+Scroll (radius 1..5), ChatScreen scroll protection
        Identifier presetBefore = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset());
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().scroll(1.0);
        context.waitTick();
        context.getInput().releaseShift();
        syncPackets(connection);
        Identifier presetAfter = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset());
        assertFalse(presetBefore.equals(presetAfter), "Shift+Scroll must cycle active preset");
        assertEquals(0, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Shift+Scroll must not change selected hotbar slot");

        context.getInput().holdKey(PaveletKeyBindings.KEY_MODIFIER_RADIUS);
        context.waitTick();
        for (int i = 0; i < 6; i++) {
            context.getInput().scroll(1.0);
            context.waitTick();
        }
        context.getInput().releaseKey(PaveletKeyBindings.KEY_MODIFIER_RADIUS);
        syncPackets(connection);
        assertEquals(5, context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).radiusOverride()),
                "R+Scroll up must clamp radius at MAX_RADIUS = 5");

        // Open ChatScreen -> Shift+Scroll must NOT change preset while screen is open
        Identifier presetBeforeGuiScroll = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset());
        context.getInput().pressKey(options -> options.keyChat);
        context.waitForScreen(ChatScreen.class);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().scroll(1.0);
        context.waitTick();
        context.getInput().releaseShift();
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        assertEquals(presetBeforeGuiScroll,
                context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset()),
                "Scroll must not be intercepted by Pavelet while ChatScreen is open");

        // Open InventoryScreen (Creative/Survival inventory) -> Shift+Scroll must NOT change preset
        context.getInput().pressKey(options -> options.keyInventory);
        context.waitFor(c -> ClientCompat.getScreen(c) != null, 40);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().scroll(1.0);
        context.waitTick();
        context.getInput().releaseShift();
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        assertEquals(presetBeforeGuiScroll,
                context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset()),
                "Scroll must not be intercepted by Pavelet while Inventory screen is open");

        // Open PauseScreen -> Shift+Scroll must NOT change preset
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(PauseScreen.class);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().scroll(1.0);
        context.waitTick();
        context.getInput().releaseShift();
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitForScreen(null);
        assertEquals(presetBeforeGuiScroll,
                context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset()),
                "Scroll must not be intercepted by Pavelet while PauseScreen is open");

        // Multi-level Creative Build + Undo/Redo over flowers & double-tall grass (ascending Y check)
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl preset pavelet:rustic_dirt_path");
        runPlayerCommand(server, "pvl radius 2");
        syncPackets(connection);
        prepareGrassArena(server, -5, 25, -10, 15, groundY);

        // Plant Poppy, Dandelion, and Tall Grass directly along Path 1 corridor
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            for (int x = 3; x <= 11; x += 2) {
                level.setBlock(new BlockPos(x, groundY + 1, 0), Blocks.POPPY.defaultBlockState(), Block.UPDATE_ALL);
                DoublePlantBlock.placeAt(level, Blocks.TALL_GRASS.defaultBlockState(), new BlockPos(x, groundY + 1, 1), Block.UPDATE_ALL);
            }
        });
        syncPackets(connection);

        // Verify /pvl help displays Quick Guide with clickable [Open Menu] button
        clearClientChat(context);
        sendClientCommand(context, "pvl help");
        syncPackets(connection);
        context.waitTicks(3);
        assertTrue(chatContainsText(context, "Pavelet Quick Guide"), "/pvl help must display Quick Guide in chat");
        assertEquals("/pvl menu", findChatClickCommand(context, "Open Menu"),
                "/pvl help must include clickable [Open Menu] running /pvl menu");

        // Verify clicking [Open Menu] (sendUnattendedCommand) opens PaveletPresetScreen directly
        context.runOnClient(client -> client.getConnection().sendUnattendedCommand("pvl menu", null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(null);

        // Verify typing /pvl menu (sendCommand) AND pressing Open Menu keybind (K) open PaveletPresetScreen directly
        sendClientCommand(context, "pvl menu");
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(null);

        context.getInput().pressKey(PaveletKeyBindings.KEY_OPEN_MENU);
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Cancel");
        context.waitForScreen(null);

        // Path 1: Rustic Dirt Path across Z = 0 - verify 2-step Shift+RMB Confirm Before Build (default ON)
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 10.5, groundY, 0.5, new BlockPos(12, groundY, 0));
        sleepWallClock(450);
        clearHudLockout(context);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        context.waitTicks(3);
        assertEquals(0, countBlocks(server, 1, 13, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK)),
                "First Shift+RMB with Confirm Before Build ON must arm prompt without building yet");
        assertContains(getHudOverlayText(context), "Confirm build?",
                "First Shift+RMB must show 3-second Confirm build? prompt");

        // Second Shift+RMB within 3s confirms and builds Path 1 cleanly
        sleepWallClock(250);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        waitUntilBuildCompletes(context, server, connection);

        int path1Mutated = countBlocks(server, 1, 13, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        assertTrue(path1Mutated >= 10, "Creative Path 1 must place >= 10 path blocks, got " + path1Mutated);
        int flowersRemaining = countBlocks(server, 2, 12, -2, 2, groundY + 1, s -> !s.isAir());
        assertEquals(0, flowersRemaining, "Creative Path 1 must clear all corridor flora");

        // Path 2: Stone Cobble Road across Z = 8
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        syncPackets(connection);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 8.5, new BlockPos(2, groundY, 8));
        placeWaypointByClick(context, server, connection, 10.5, groundY, 8.5, new BlockPos(12, groundY, 8));
        runPlayerCommand(server, "pvl confirm");
        waitUntilBuildCompletes(context, server, connection);

        int path2Mutated = countBlocks(server, 1, 13, 5, 11, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        assertTrue(path2Mutated >= 10, "Creative Path 2 must place >= 10 path blocks, got " + path2Mutated);

        // Undo #1 -> reverts Path 2 only, Path 1 remains intact
        runPlayerCommand(server, "pvl undo path");
        syncPackets(connection);
        context.waitTicks(3);
        assertEquals(0, countBlocks(server, 1, 13, 5, 11, groundY, s -> !s.is(Blocks.GRASS_BLOCK)),
                "Undo #1 must fully revert Path 2");
        assertTrue(countBlocks(server, 1, 13, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK)) >= 10,
                "Undo #1 must keep Path 1 intact");

        // Undo #2 -> reverts Path 1 AND restores Poppy/Tall Grass without dropping items
        runPlayerCommand(server, "pvl undo path");
        syncPackets(connection);
        context.waitTicks(4);
        assertEquals(0, countBlocks(server, 1, 13, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK)),
                "Undo #2 must fully revert Path 1");
        int restoredFlora = countBlocks(server, 3, 11, 0, 1, groundY + 1, s -> s.is(Blocks.POPPY) || s.is(Blocks.TALL_GRASS));
        assertTrue(restoredFlora >= 6, "Undo #2 must restore flowers & tall grass, restored: " + restoredFlora);
        assertEquals(0, countDroppedItems(server, 1, 13, -3, 3, groundY),
                "Ascending-Y Creative undo must restore ground before flora with 0 dropped flower items");

        // Redo #1 & Redo #2 -> re-apply both paths chronologically
        runPlayerCommand(server, "pvl redo path");
        runPlayerCommand(server, "pvl redo path");
        syncPackets(connection);
        context.waitTicks(3);
        assertTrue(countBlocks(server, 1, 13, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK)) >= 10,
                "Redo #1 must rebuild Path 1");
        assertTrue(countBlocks(server, 1, 13, 5, 11, groundY, s -> !s.is(Blocks.GRASS_BLOCK)) >= 10,
                "Redo #2 must rebuild Path 2");
    }

    /**
     * S-07 & S-08: Survival Contextual HUD, Tab 4 Materials (with Tool Durability),
     * Progressive 1-by-1 deduction from custom-named Shulker Box, Persistent 3D Active Build Guide
     * across slot switches, Proximity pacing, and completion cleanup.
     */
    private static void testSurvivalHudMaterialsAndProgressiveGuide(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] S-07 & S-08: Survival HUD, Materials tab, Progressive deduction & 3D Active Guide");
        prepareGrassArena(server, -10, 26, -10, 10, groundY);

        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            cfg.survivalReachDistance = 4.5;
            cfg.survivalBlocksPerSecond = 10;
            cfg.requireMaterialsInSurvival = true;
            cfg.consumeToolDurability = true;
            cfg.allowSurvivalAutoBuild = true;
            PaveletConfig.save();
        });
        server.runCommand("gamemode survival @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl on");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");

        // S-07: Insufficient materials -> HUD shows Need: and Materials tab shows deficit + Tool Durability
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setItem(1, new ItemStack(Items.WOODEN_PICKAXE));
            player.getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, 2));
            player.getInventory().setSelectedSlot(0);
        });
        syncPackets(connection);

        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 12.5, groundY, 0.5, new BlockPos(14, groundY, 0));
        // Look away from planned blocks so HUD displays route deficit summary rather than target block slot hint
        context.getInput().lookAt(0f, -35f);
        context.waitTicks(2);
        clearHudLockout(context);
        String deficitHud = waitForHudContaining(context, "Need:", 40);
        assertContains(deficitHud, "Stone Cobble Road", "Contextual HUD must show active preset name");

        // Open Materials Tab in-game & screenshot
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Materials");
        context.waitTicks(2);
        assertTrue(screenContainsText(context, "Active Route:"), "Materials tab must display Active Route banner");
        assertTrue(screenContainsText(context, "Missing"), "Materials tab must display Missing status for deficit");
        assertTrue(screenContainsText(context, "Tool Durability Requirements"),
                "Materials tab must display Tool Durability Requirements sub-table");
        captureScreenshot(context, "09_gui_survival_materials_tab");
        clickButtonExact(context, "Cancel");
        context.waitForScreen(null);

        // S-08: Restock via custom-named Shulker Box -> confirm -> verify progressive 1-by-1 deduction & 3D Active Guide
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
            player.getInventory().setItem(2, new ItemStack(Items.DIAMOND_SHOVEL));

            ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
            shulker.set(DataComponents.CUSTOM_NAME, Component.literal("Proyek Jalan"));
            shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(
                    new ItemStack(Items.COBBLESTONE, 64),
                    new ItemStack(Items.STONE_BRICKS, 64),
                    new ItemStack(Items.MOSSY_COBBLESTONE, 64),
                    new ItemStack(Items.ANDESITE, 64),
                    new ItemStack(Items.GRAVEL, 64),
                    new ItemStack(Items.COARSE_DIRT, 64)
            )));
            player.getInventory().setItem(9, shulker);
            player.getInventory().setSelectedSlot(0);
        });
        syncPackets(connection);

        int initialTotalStoneMaterials = countStoneRoadMaterials(server, connection);
        assertEquals(384, initialTotalStoneMaterials, "Shulker must hold 6x64 = 384 stone road materials");

        // Stand near start (x=2) and confirm!
        teleportPlayerAndAim(context, server, connection, 2.5, groundY + 1, 0.5, new BlockPos(4, groundY, 0));
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(2);

        // Assert active 3D guide synced AND materials were NOT deducted upfront!
        assertTrue(ClientActiveBuildState.getInstance().isActive(),
                "SyncActiveBuildPayload must activate ClientActiveBuildState in Survival");
        int rightAfterConfirm = countStoneRoadMaterials(server, connection);
        int placedImmediately = countBlocks(server, 0, 16, -4, 4, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        assertEquals(initialTotalStoneMaterials - placedImmediately, rightAfterConfirm,
                "Materials must be deducted progressively 1-by-1, never all upfront");

        // Switch player to empty hotbar slot 8 -> 3D active build guide must remain visible!
        context.runOnClient(c -> c.player.getInventory().setSelectedSlot(8));
        context.waitTicks(2);
        assertTrue(ClientActiveBuildState.getInstance().isActive(),
                "Persistent 3D active build guide must remain active after switching hotbar slots");
        teleportPlayerAndAim(context, server, connection, 0.5, groundY + 1, 3.0, new BlockPos(8, groundY, 0));
        captureScreenshot(context, "10_survival_active_build_guide");
        int guideGizmos = countFinalizedGizmoPrimitives(context);
        assertTrue(guideGizmos >= 20,
                "Persistent Survival 3D active build guide must finalize Gizmo primitives while holding empty slot, got " + guideGizmos);
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedBlockCount() > 0,
                "Persistent Survival 3D active build guide must also render textured ghost blocks");
        selectHotbarSlot(context, server, connection, 0);

        // Walk progressively along the path in reach so proximity builder finishes every block
        for (double walkX : new double[]{2.5, 5.5, 8.5, 11.5, 14.5}) {
            teleportPlayerAndAim(context, server, connection, walkX, groundY + 1, 0.5, new BlockPos((int) walkX + 1, groundY, 0));
            context.waitTicks(35);
        }
        waitUntilBuildCompletes(context, server, connection);

        assertFalse(ClientActiveBuildState.getInstance().isActive(),
                "3D active build guide must clear upon path completion");
        int finalPlaced = countBlocks(server, 0, 16, -4, 4, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        int finalMaterials = countStoneRoadMaterials(server, connection);
        assertTrue(finalPlaced >= 12, "Survival proximity build must place >= 12 blocks, got " + finalPlaced);
        assertEquals(initialTotalStoneMaterials - finalPlaced, finalMaterials,
                "Total deducted items from Shulker Box must equal exact placed block count");

        // Verify Shulker Box custom name remained completely intact
        String shulkerName = server.computeOnServer(mcServer -> {
            ServerPlayer p = connection.getServerPlayer();
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (s.is(Items.SHULKER_BOX)) {
                    Component custom = s.get(DataComponents.CUSTOM_NAME);
                    return custom != null ? custom.getString() : "";
                }
            }
            return "";
        });
        assertEquals("Proyek Jalan", shulkerName, "Shulker Box custom name must be preserved after deductions");
    }

    /**
     * S-09: Pause on missing material mid-build, auto-resume after restock, and /pvl cancel with 0 lost items.
     */
    private static void testSurvivalPauseRestockAndCancel(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] S-09: Pause on missing material, restock auto-resume & /pvl cancel");
        prepareGrassArena(server, -10, 26, -10, 10, groundY);
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            cfg.survivalReachDistance = 4.5;
            cfg.survivalBlocksPerSecond = 5;
            PaveletConfig.save();
        });
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");
        giveStoneRoadKit(server, connection);
        selectHotbarSlot(context, server, connection, 0);

        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 14.5, groundY, 0.5, new BlockPos(16, groundY, 0));

        // Stand at start & confirm
        teleportPlayerAndAim(context, server, connection, 2.5, groundY + 1, 0.5, new BlockPos(4, groundY, 0));
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(6);

        // Remove all stone road materials from inventory while build is active -> must PAUSE, not cancel!
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack st = player.getInventory().getItem(i);
                if (st.is(Items.COBBLESTONE) || st.is(Items.STONE_BRICKS)
                        || st.is(Items.MOSSY_COBBLESTONE) || st.is(Items.ANDESITE)
                        || st.is(Items.GRAVEL) || st.is(Items.COARSE_DIRT)) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
            }
        });
        syncPackets(connection);

        String pauseHud = waitForHudContaining(context, "Paused", 40);
        assertContains(pauseHud, "Missing", "Paused HUD must report missing material");
        Item pausedItem = server.computeOnServer(s -> PathBuildQueue.getInstance()
                .getActiveTask(connection.getServerPlayer().getUUID())
                .map(PathBuildTask::getPausedMissingItem)
                .orElse(null));
        assertTrue(pausedItem != null, "Active PathBuildTask must record pausedMissingItem");

        // Restock materials -> must auto-resume!
        int placedWhilePaused = countBlocks(server, 0, 18, -4, 4, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        giveStoneRoadKit(server, connection);
        // Capture items & placed count atomically on the same server tick right after restock
        int[] restockSnapshot = server.computeOnServer(mcServer -> {
            var inv = connection.getServerPlayer().getInventory();
            int items = InventoryValidator.countItem(inv, Items.COBBLESTONE)
                    + InventoryValidator.countItem(inv, Items.STONE_BRICKS)
                    + InventoryValidator.countItem(inv, Items.MOSSY_COBBLESTONE)
                    + InventoryValidator.countItem(inv, Items.ANDESITE)
                    + InventoryValidator.countItem(inv, Items.GRAVEL)
                    + InventoryValidator.countItem(inv, Items.COARSE_DIRT);
            ServerLevel level = mcServer.overworld();
            int placed = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = 0; x <= 18; x++) {
                for (int z = -4; z <= 4; z++) {
                    pos.set(x, groundY, z);
                    if (!level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
                        placed++;
                    }
                }
            }
            return new int[]{items, placed};
        });
        int itemsAtRestock = restockSnapshot[0];
        int placedAtRestock = restockSnapshot[1];
        syncPackets(connection);

        teleportPlayerAndAim(context, server, connection, 5.5, groundY + 1, 0.5, new BlockPos(7, groundY, 0));
        context.waitTicks(20);
        int placedAfterResume = countBlocks(server, 0, 18, -4, 4, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        assertTrue(placedAfterResume > placedWhilePaused,
                "Restocking missing materials must automatically resume placement");

        // Cancel mid-build via /pvl cancel -> task & 3D guide clear, 0 lost items
        runPlayerCommand(server, "pvl cancel");
        syncPackets(connection);
        context.waitTicks(3);

        UUID playerUuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerUuid), "/pvl cancel must stop active build task");
        assertFalse(ClientActiveBuildState.getInstance().isActive(), "/pvl cancel must clear 3D active build guide");

        int placedAtCancel = countBlocks(server, 0, 18, -4, 4, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        int itemsAfterCancel = countStoneRoadMaterials(server, connection);
        int placedSinceRestock = placedAtCancel - placedAtRestock;
        assertEquals(itemsAtRestock - placedSinceRestock, itemsAfterCancel,
                "Cancelling progressive Survival build must leave zero lost items");
    }

    /**
     * S-10: Tool breaking auto-replacement and clean stop on tool exhaustion.
     */
    private static void testSurvivalToolBreakReplacementAndExhaustion(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] S-10: Tool breaking auto-replacement & exhaustion safety");
        prepareGrassArena(server, -10, 26, -10, 10, groundY);
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = false; // Instant batch mode for deterministic tool break check
            cfg.ticksPerBatch = 10;
            cfg.consumeToolDurability = true;
            cfg.requireCorrectToolType = true;
            PaveletConfig.save();
        });
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");

        // Part 1: Clickable Chat buttons ([View Status] & [Clear Waypoints]) on missing-material error
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, connection, 0);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 8.5, groundY, 0.5, new BlockPos(10, groundY, 0));
        clearClientChat(context);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(3);

        String viewStatusCmd = findChatClickCommand(context, "View Status");
        String clearWpCmd = findChatClickCommand(context, "Clear Waypoints");
        assertTrue(viewStatusCmd != null && viewStatusCmd.contains("pvl status"),
                "Missing-material chat must include clickable [View Status] running /pvl status, got: " + viewStatusCmd);
        assertTrue(clearWpCmd != null && clearWpCmd.contains("pvl clear"),
                "Missing-material chat must include clickable [Clear Waypoints] running /pvl clear, got: " + clearWpCmd);

        sendClientCommand(context, viewStatusCmd);
        syncPackets(connection);
        sendClientCommand(context, clearWpCmd);
        syncPackets(connection);
        context.waitTicks(2);
        assertEquals(0, ClientWaypointSession.getInstance().size(),
                "Executing clickable [Clear Waypoints] command must clear active waypoints");

        // Part 2: Mixed Grass (Shovel) + Stone (Pickaxe) terrain -> prioritizes highest-durability tools over low-durability ones!
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = 6; x <= 14; x++) {
                for (int z = -4; z <= 4; z++) {
                    pos.set(x, groundY, z);
                    level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }

            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();

            // Hold low-durability wooden shovel (59 dur) in slot 0, while Netherite Shovel (2031 dur) sits in slot 3
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            ItemStack lowPick = new ItemStack(Items.WOODEN_PICKAXE);
            lowPick.setDamageValue(lowPick.getMaxDamage() - 2);
            player.getInventory().setItem(1, lowPick);
            player.getInventory().setItem(2, new ItemStack(Items.IRON_PICKAXE));
            player.getInventory().setItem(3, new ItemStack(Items.NETHERITE_SHOVEL));

            player.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 64));
            player.getInventory().setItem(10, new ItemStack(Items.STONE_BRICKS, 64));
            player.getInventory().setItem(11, new ItemStack(Items.MOSSY_COBBLESTONE, 64));
            player.getInventory().setItem(12, new ItemStack(Items.ANDESITE, 64));
            player.getInventory().setItem(13, new ItemStack(Items.GRAVEL, 64));
            player.getInventory().setItem(14, new ItemStack(Items.COARSE_DIRT, 64));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, connection, 0);

        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 10.5, groundY, 0.5, new BlockPos(12, groundY, 0));
        runPlayerCommand(server, "pvl confirm");
        waitUntilBuildCompletes(context, server, connection);

        int[] damages = server.computeOnServer(mcServer -> {
            ServerPlayer p = connection.getServerPlayer();
            int woodenShovelDamage = -1;
            int netheriteShovelDamage = -1;
            int woodenPickDamage = -1;
            int ironPickDamage = -1;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (st.is(Items.WOODEN_SHOVEL)) woodenShovelDamage = st.getDamageValue();
                if (st.is(Items.NETHERITE_SHOVEL)) netheriteShovelDamage = st.getDamageValue();
                if (st.is(Items.WOODEN_PICKAXE)) woodenPickDamage = st.getDamageValue();
                if (st.is(Items.IRON_PICKAXE)) ironPickDamage = st.getDamageValue();
            }
            return new int[]{woodenShovelDamage, netheriteShovelDamage, woodenPickDamage, ironPickDamage};
        });
        assertEquals(0, damages[0], "Lower-durability Wooden Shovel must remain untouched when Netherite Shovel is available");
        assertTrue(damages[1] > 0, "Highest-durability Netherite Shovel must be worn directly from inventory");
        assertTrue(damages[3] > 0, "Highest-durability Iron Pickaxe must be worn over 2-dur Wooden Pickaxe");
        assertTrue(server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().is(Items.WOODEN_SHOVEL)),
                "In-place tool selection must keep the player's bound Wooden Shovel untouched in main hand");
        assertTrue(countBlocks(server, 0, 14, -3, 3, groundY, s -> !s.is(Blocks.GRASS_BLOCK) && !s.is(Blocks.STONE)) >= 12,
                "Path across mixed grass+stone terrain must complete seamlessly using highest-durability tools");

        // Part 3: Upfront durability rejection + Mid-build Tool Drop/Exhaustion -> PAUSE & AUTO-RESUME on restock
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = 0; x <= 16; x++) {
                for (int z = -4; z <= 4; z++) {
                    pos.set(x, groundY, z);
                    level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL)); // For waypoint plotting only
            ItemStack dyingPick = new ItemStack(Items.WOODEN_PICKAXE);
            dyingPick.setDamageValue(dyingPick.getMaxDamage() - 2); // Only 2 durability left, NO spare!
            player.getInventory().setItem(1, dyingPick);
            player.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 64));
            player.getInventory().setItem(10, new ItemStack(Items.STONE_BRICKS, 64));
            player.getInventory().setItem(11, new ItemStack(Items.MOSSY_COBBLESTONE, 64));
            player.getInventory().setItem(12, new ItemStack(Items.ANDESITE, 64));
            player.getInventory().setItem(13, new ItemStack(Items.GRAVEL, 64));
            player.getInventory().setItem(14, new ItemStack(Items.COARSE_DIRT, 64));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, connection, 0);
        runPlayerCommand(server, "pvl clear");

        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 12.5, groundY, 0.5, new BlockPos(14, groundY, 0));

        // 3a. Upfront ToolDurabilityValidator must reject confirm when total pickaxe durability is insufficient
        clearClientChat(context);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(2);
        assertTrue(chatContainsText(context, "Insufficient tool durability"),
                "Upfront validation must reject confirm when pickaxe durability is insufficient");

        // 3b. Add spare pickaxe to pass confirm in proximity mode, then drop/remove spare mid-build -> dying pickaxe breaks & PAUSES cleanly!
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            cfg.survivalBlocksPerSecond = 2;
            PaveletConfig.save();
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().setItem(2, new ItemStack(Items.WOODEN_PICKAXE));
        });
        syncPackets(connection);
        int initialMatBeforeExhaust = countStoneRoadMaterials(server, connection);

        clearClientChat(context);
        teleportPlayerAndAim(context, server, connection, 2.5, groundY + 1, 0.5, new BlockPos(4, groundY, 0));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);

        // Immediately remove the full spare pickaxe wherever it sits (even if auto-swapped) so ONLY the 2-durability pickaxe remains!
        UUID playerUuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack st = player.getInventory().getItem(i);
                if (st.is(Items.WOODEN_PICKAXE) && (st.getMaxDamage() - st.getDamageValue()) > 2) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
            }
        });
        syncPackets(connection);

        waitForServerCondition(context, server, mcServer -> PathBuildQueue.getInstance().getActiveTask(playerUuid)
                .map(t -> "pickaxes".equals(t.getPausedMissingToolType())).orElse(false), 120);
        syncPackets(connection);

        int placedWhilePaused = countBlocks(server, 0, 16, -4, 4, groundY, s -> !s.is(Blocks.STONE));
        int remainingMatWhilePaused = countStoneRoadMaterials(server, connection);
        assertTrue(placedWhilePaused >= 2 && placedWhilePaused <= 5,
                "Build must pause right after 2-durability pickaxe breaks with no spare, placed=" + placedWhilePaused);
        assertTrue(server.computeOnServer(s -> PathBuildQueue.getInstance().hasActiveTask(playerUuid)),
                "Active task must stay paused (not cancelled) when tool is exhausted or dropped");
        assertTrue(ClientActiveBuildState.getInstance().isActive(),
                "3D Active Build Guide must stay visible while paused for a missing tool");
        assertEquals(initialMatBeforeExhaust - placedWhilePaused, remainingMatWhilePaused,
                "Pausing on missing tool must leave zero lost materials");
        String pausedHud = waitForHudContaining(context, "Paused: Missing", 60);
        assertContains(pausedHud, "Pickaxes", "Pause Action Bar must name the missing tool type");

        // 3c. Restock an Iron Pickaxe and walk along the route -> build auto-resumes and finishes cleanly!
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalBlocksPerSecond = 10;
            PaveletConfig.save();
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().setItem(2, new ItemStack(Items.IRON_PICKAXE));
        });
        syncPackets(connection);

        for (double walkX : new double[]{4.5, 8.5, 12.5, 14.5}) {
            teleportPlayerAndAim(context, server, connection, walkX, groundY + 1, 0.5, null);
            context.waitTicks(25);
            if (!server.computeOnServer(s -> PathBuildQueue.getInstance().hasActiveTask(playerUuid))) {
                break;
            }
        }
        waitUntilBuildCompletes(context, server, connection);
        assertFalse(ClientActiveBuildState.getInstance().isActive(),
                "3D Active Build Guide must clear once resumed build completes");
        int placedAfterResume = countBlocks(server, 0, 16, -4, 4, groundY, s -> !s.is(Blocks.STONE));
        assertTrue(placedAfterResume > placedWhilePaused + 5,
                "Restoring a pickaxe must automatically resume and complete remaining path blocks");

        // Restore proximity mode default for subsequent suites
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            cfg.survivalBlocksPerSecond = 2;
            cfg.ticksPerBatch = 50;
            PaveletConfig.save();
        });
    }

    static void placeWaypointByClick(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            double standX, int groundY, double standZ,
            BlockPos targetBlock
    ) {
        teleportPlayerAndAim(context, server, connection, standX, groundY + 1, standZ, targetBlock);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        syncPackets(connection);
        context.waitTicks(2);
    }

    static void waitUntilBuildCompletes(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection
    ) {
        UUID uuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        waitForServerCondition(context, server, mcServer -> !PathBuildQueue.getInstance().hasActiveTask(uuid), 400);
        syncPackets(connection);
        context.waitTicks(3);
    }

    static void giveStoneRoadKit(TestServerContext server, TestConnectionHandle connection) {
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setItem(1, new ItemStack(Items.DIAMOND_PICKAXE));
            player.getInventory().setItem(2, new ItemStack(Items.DIAMOND_SHOVEL));
            player.getInventory().setItem(9, new ItemStack(Items.COBBLESTONE, 64));
            player.getInventory().setItem(10, new ItemStack(Items.STONE_BRICKS, 64));
            player.getInventory().setItem(11, new ItemStack(Items.MOSSY_COBBLESTONE, 64));
            player.getInventory().setItem(12, new ItemStack(Items.ANDESITE, 64));
            player.getInventory().setItem(13, new ItemStack(Items.GRAVEL, 64));
            player.getInventory().setItem(14, new ItemStack(Items.COARSE_DIRT, 64));
            player.getInventory().setSelectedSlot(0);
        });
    }

    static int countStoneRoadMaterials(TestServerContext server, TestConnectionHandle connection) {
        return server.computeOnServer(mcServer -> {
            var inv = connection.getServerPlayer().getInventory();
            return InventoryValidator.countItem(inv, Items.COBBLESTONE)
                    + InventoryValidator.countItem(inv, Items.STONE_BRICKS)
                    + InventoryValidator.countItem(inv, Items.MOSSY_COBBLESTONE)
                    + InventoryValidator.countItem(inv, Items.ANDESITE)
                    + InventoryValidator.countItem(inv, Items.GRAVEL)
                    + InventoryValidator.countItem(inv, Items.COARSE_DIRT);
        });
    }
}
