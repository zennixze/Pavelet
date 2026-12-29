package com.pavelet.gametest;

import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.client.interaction.BlueprintAutoPickHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.render.TexturedGhostBlockRenderer;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.generator.PathBuildQueue;
import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static com.pavelet.gametest.CreativeAndSurvivalGameTests.*;
import static com.pavelet.gametest.GameTestSupport.*;

/**
 * Automates Session D (Visual Blueprint Mode: S-11, S-12) and Session E
 * (Safety & Lifecycle: S-13 Two-Step Override, S-14 Death/Respawn & Spectator/Adventure guards).
 */
public final class BlueprintAndLifecycleGameTests {

    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-gametest-bp");

    private BlueprintAndLifecycleGameTests() {}

    public static void runBlueprintAndLifecycleSuites(
            ClientGameTestContext context,
            TestServerContext server,
            TestServerConnection connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] === Starting Session D: Visual Blueprint Mode ===");
        testVisualBlueprintAndAutoPick(context, server, connection, groundY);
        LOGGER.info("[Pavelet GameTest] === Session D PASSED ===");

        LOGGER.info("[Pavelet GameTest] === Starting Session E: Safety & Lifecycle ===");
        testTwoStepOverrideConfirmation(context, server, connection, groundY);
        testDeathRespawnAndGamemodeGuards(context, server, connection, groundY);
        LOGGER.info("[Pavelet GameTest] === Session E PASSED ===");
    }

    /**
     * S-11 & S-12: allowSurvivalAutoBuild = OFF -> [Server • Visual Blueprint] badge, /pvl confirm rejected,
     * Shift+RMB Lock/Unlock, zero-packet HUD Slot Hints, opt-in Blueprint Auto-Pick + Sneak Pause
     * + Combat/Food/Empty/Unrelated Immunity Guards.
     */
    private static void testVisualBlueprintAndAutoPick(
            ClientGameTestContext context,
            TestServerContext server,
            TestServerConnection connection,
            int groundY
    ) {
        prepareGrassArena(server, -10, 26, -10, 10, groundY);
        server.runCommand("gamemode survival @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl on");
        runPlayerCommand(server, "pvl preset pavelet:rustic_dirt_path");
        runPlayerCommand(server, "pvl radius 2");
        syncPackets(connection);

        // Turn Survival Auto-Build OFF via Tab 3 Gameplay Page 2/2 and ensure Auto-Pick is OFF
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Gameplay");
        clickButtonExact(context, "▶");
        clickButtonContaining(context, "Survival Auto-Build:");
        assertTrue(screenContainsText(context, "Survival Auto-Build: OFF"),
                "Survival Auto-Build toggle must switch to OFF");
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        server.runCommand("pvl reload"); // Broadcast synced config to client
        syncPackets(connection);
        context.waitTicks(2);

        // Reopen GUI -> must display [Server • Visual Blueprint] badge
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        assertTrue(screenContainsText(context, "[Server • Visual Blueprint]"),
                "Survival player with allowSurvivalAutoBuild=OFF must see [Server • Visual Blueprint] badge");
        clickButtonExact(context, "Cancel");
        context.waitForScreen(null);

        // Equip Blueprint kit: Shovel(slot 0), Cobblestone(slot 2), Sword(slot 4), Beef(slot 5), Oak Planks(slot 6), Gravel(inv slot 15)
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, 32));
            player.getInventory().setItem(4, new ItemStack(Items.DIAMOND_SWORD));
            player.getInventory().setItem(5, new ItemStack(Items.COOKED_BEEF, 16));
            player.getInventory().setItem(6, new ItemStack(Items.OAK_PLANKS, 16));
            player.getInventory().setItem(15, new ItemStack(Items.GRAVEL, 16));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, connection, 0);

        // Plot 2 waypoints
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 10.5, groundY, 0.5, new BlockPos(12, groundY, 0));

        // /pvl confirm must be rejected in Survival when allowSurvivalAutoBuild = OFF
        UUID playerUuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(2);
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(playerUuid),
                "/pvl confirm must not start auto-build in Survival when allowSurvivalAutoBuild=OFF");

        // Shift + RMB on ground -> LOCK stencil locally
        teleportPlayerAndAim(context, server, connection, 0.5, groundY + 1, 0.5, new BlockPos(2, groundY, 0));
        sleepWallClock(450);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        context.waitTicks(3);
        assertTrue(PaveletServerState.isStencilLocked(), "Shift+RMB must lock visual Blueprint stencil");

        // Inspect planned states to locate deterministic Dirt Path, Cobblestone, Gravel, and Coarse Dirt positions
        Map<BlockPos, BlockState> planned = context.computeOnClient(client -> {
            PathPreset preset = PathPresetManager.getPreset(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));
            return ClientWaypointSession.getInstance().getOrComputePlannedStates(client.level, preset, 2);
        });
        BlockPos dirtPathPos = findBlockMatching(planned, s -> s.is(Blocks.DIRT_PATH));
        BlockPos cobblePos = findBlockMatching(planned, s -> s.is(Blocks.COBBLESTONE));
        BlockPos gravelPos = findBlockMatching(planned, s -> s.is(Blocks.GRAVEL));
        BlockPos missingPos = findBlockMatching(planned, s -> s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.STONE));
        assertTrue(dirtPathPos != null, "Planned rustic_dirt_path must contain a Dirt Path position");
        assertTrue(cobblePos != null, "Planned rustic_dirt_path must contain a Cobblestone position");

        // S-11: Visual-Only HUD Slot Hints with ZERO hotbar auto-switching
        aimAtPlannedBlock(context, server, connection, dirtPathPos);
        clearHudLockout(context);
        String dirtHint = waitForHudContaining(context, "(Shovel • Slot 1)", 30);
        assertContains(dirtHint, "LOCKED • Visual Only", "HUD tag must show LOCKED • Visual Only when Auto-Pick OFF");
        assertEquals(0, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Visual-Only Blueprint must never switch hotbar slots");

        aimAtPlannedBlock(context, server, connection, cobblePos);
        clearHudLockout(context);
        String cobbleHint = waitForHudContaining(context, "(Slot 3)", 30);
        assertContains(cobbleHint, "Cobblestone", "HUD must show Cobblestone slot hint");
        assertEquals(0, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Slot must stay 0 when Blueprint Auto-Pick is OFF");
        captureScreenshot(context, "11_blueprint_visual_slot_hint");
        int blueprintGizmos = countFinalizedGizmoPrimitives(context);
        assertTrue(blueprintGizmos >= 20,
                "Visual Blueprint frame must finalize 3D stencil Gizmo primitives, got " + blueprintGizmos);
        assertTrue(TexturedGhostBlockRenderer.getLastSubmittedBlockCount() > 0,
                "Visual Blueprint frame must render textured ghost blocks");

        if (gravelPos != null) {
            aimAtPlannedBlock(context, server, connection, gravelPos);
            clearHudLockout(context);
            waitForHudContaining(context, "(In Inv)", 30);
        }
        if (missingPos != null) {
            aimAtPlannedBlock(context, server, connection, missingPos);
            clearHudLockout(context);
            waitForHudContaining(context, "(Missing)", 30);
        }

        // S-12: Opt-In Blueprint Auto-Pick: ON + Sneak Pause + Combat/Food/Empty/Unrelated Immunity
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonContaining(context, "Visual");
        clickButtonContaining(context, "Blueprint Auto-Pick:");
        assertTrue(screenContainsText(context, "Blueprint Auto-Pick: ON"), "Blueprint Auto-Pick must toggle ON");
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);

        // Aim at Cobblestone, then hold Shift FIRST before selecting Shovel (slot 0) -> Sneak Pause must keep slot 0!
        aimAtPlannedBlock(context, server, connection, cobblePos);
        context.getInput().holdShift();
        context.waitTicks(2);
        context.runOnClient(c -> {
            c.player.getInventory().setSelectedSlot(0);
            BlueprintAutoPickHandler.resetCooldown();
        });
        context.waitTicks(5);
        assertEquals(0, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Sneak Pause must prevent Auto-Pick from hijacking slot while holding Shift");
        context.getInput().releaseShift();

        // Now release Shift -> Auto-Pick switches from Shovel (0) to Cobblestone (2)!
        context.runOnClient(c -> BlueprintAutoPickHandler.resetCooldown());
        context.waitTicks(5);
        assertEquals(2, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Opt-in Blueprint Auto-Pick must switch to Cobblestone (slot 2)");

        // Break cobblePos into AIR and aim at the dirt floor underneath it -> Auto-Pick must STILL pick Cobblestone (slot 2)!
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            level.setBlock(cobblePos.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(cobblePos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        syncPackets(connection);
        teleportPlayerAndAim(
                context, server, connection,
                cobblePos.getX() + 0.5, cobblePos.getY() + 1.0, cobblePos.getZ() + 1.3,
                cobblePos.below()
        );
        context.runOnClient(c -> {
            c.player.getInventory().setSelectedSlot(0);
            BlueprintAutoPickHandler.resetCooldown();
        });
        clearHudLockout(context);
        context.waitTicks(5);
        assertEquals(2, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                "Blueprint Auto-Pick must still select Cobblestone (slot 2) when aiming into a dug-out AIR hole");
        String airHoleHud = waitForHudContaining(context, "Cobblestone", 20);
        assertContains(airHoleHud, "(Slot 3)", "HUD must keep showing Cobblestone slot hint when aiming into an AIR hole");

        // Restore cobblePos to Grass Block before continuing immunity & unlock tests
        server.runOnServer(mcServer -> mcServer.overworld().setBlock(cobblePos, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL));
        syncPackets(connection);
        aimAtPlannedBlock(context, server, connection, cobblePos);

        // Combat (Sword slot 4), Food (Beef slot 5), Unrelated (Planks slot 6), Empty (slot 8) -> NEVER hijacked!
        for (int protectedSlot : new int[]{4, 5, 6, 8}) {
            context.runOnClient(c -> {
                c.player.getInventory().setSelectedSlot(protectedSlot);
                BlueprintAutoPickHandler.resetCooldown();
            });
            context.waitTicks(4);
            assertEquals(protectedSlot, context.computeOnClient(c -> c.player.getInventory().getSelectedSlot()),
                    "Auto-Pick must never hijack protected slot " + protectedSlot);
        }

        // Unlock stencil via Shift + RMB (holding Shovel in slot 0; Sneak Pause protects Shift+RMB!)
        context.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
        sleepWallClock(450);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        context.waitTicks(3);
        assertFalse(PaveletServerState.isStencilLocked(), "Shift+RMB must unlock Blueprint stencil");

        // Re-lock stencil and manually complete 100% of planned blocks -> must auto-complete, unlock, clear beacons/rails & show toast
        sleepWallClock(450);
        context.getInput().holdShift();
        context.waitTick();
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.getInput().releaseShift();
        context.waitTicks(3);
        assertTrue(PaveletServerState.isStencilLocked(), "Second Shift+RMB must re-lock Blueprint stencil");

        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            for (var entry : planned.entrySet()) {
                level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_ALL);
            }
        });
        syncPackets(connection);
        context.waitTicks(6); // Past 3-tick completion debounce

        assertFalse(PaveletServerState.isStencilLocked(),
                "Completing 100% of planned blocks while Blueprint stencil is locked must auto-unlock stencil");
        assertTrue(ClientWaypointSession.getInstance().isEmpty(),
                "Completing 100% of planned blocks while Blueprint stencil is locked must auto-clear waypoints/beacons/rails");
        assertContains(getHudOverlayText(context), "Blueprint Completed!",
                "Completing locked Blueprint must display Blueprint Completed! Action Bar toast");
        // Verify rendered frame has 0 leftover textured ghost blocks
        captureScreenshot(context, "11b_blueprint_auto_completed");
        assertEquals(0, TexturedGhostBlockRenderer.getLastSubmittedBlockCount(),
                "Completed Blueprint must leave 0 textured ghost blocks");

        // Restore defaults (allowSurvivalAutoBuild=true, enableBlueprintAutoPick=false)
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.allowSurvivalAutoBuild = true;
            cfg.enableBlueprintAutoPick = false;
            PaveletConfig.save();
        });
        context.runOnClient(c -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.allowSurvivalAutoBuild = true;
            cfg.enableBlueprintAutoPick = false;
            PaveletConfig.save();
        });
        server.runCommand("pvl reload");
        runPlayerCommand(server, "pvl clear");
        syncPackets(connection);
    }

    /**
     * S-13: Two-Step Override Confirmation when confirming Path 2 while Path 1 is still active.
     */
    private static void testTwoStepOverrideConfirmation(
            ClientGameTestContext context,
            TestServerContext server,
            TestServerConnection connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] S-13: Two-Step Override Confirmation");
        prepareGrassArena(server, -10, 26, -10, 14, groundY);
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            cfg.survivalBlocksPerSecond = 1; // Slow pace so Path 1 remains active
            PaveletConfig.save();
        });
        server.runCommand("gamemode survival @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");
        giveStoneRoadKit(server, connection);
        selectHotbarSlot(context, server, connection, 0);

        // Start Path 1 across Z = 0
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 12.5, groundY, 0.5, new BlockPos(14, groundY, 0));
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(3);

        UUID uuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        PathBuildTask path1Task = server.computeOnServer(s -> PathBuildQueue.getInstance().getActiveTask(uuid).orElse(null));
        assertTrue(path1Task != null && !path1Task.isComplete(), "Path 1 must be actively building");

        // Plot Path 2 across Z = 6
        placeWaypointByClick(context, server, connection, 0.5, groundY, 6.5, new BlockPos(2, groundY, 6));
        placeWaypointByClick(context, server, connection, 10.5, groundY, 6.5, new BlockPos(12, groundY, 6));

        // Confirmation #1 -> warning only; Path 1 must remain active + chat must offer clickable [Cancel & Start]!
        clearClientChat(context);
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(2);
        PathBuildTask afterFirstConfirm = server.computeOnServer(s -> PathBuildQueue.getInstance().getActiveTask(uuid).orElse(null));
        assertTrue(afterFirstConfirm == path1Task && !path1Task.isCancelled(),
                "First override confirm must keep Path 1 running and issue warning");
        assertContains(getHudOverlayText(context), "Previous path still building",
                "First override confirm must show 5s warning on Action Bar");
        String cancelAndStartCmd = findChatClickCommand(context, "Cancel & Start");
        assertTrue(cancelAndStartCmd != null && cancelAndStartCmd.contains("pvl confirm"),
                "First override confirm must show clickable [Cancel & Start] chat button, got: " + cancelAndStartCmd);

        // Wait >5 seconds so the override warning expires safely -> Path 1 must still be running and next confirm must warn again!
        sleepWallClock(5200);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(2);
        PathBuildTask afterExpiredReconfirm = server.computeOnServer(s -> PathBuildQueue.getInstance().getActiveTask(uuid).orElse(null));
        assertTrue(afterExpiredReconfirm == path1Task && !path1Task.isCancelled(),
                "Confirming after 5s expiry must warn again rather than immediately cancelling Path 1");

        // Confirmation #2 within 5s via the clickable [Cancel & Start] command -> cancels Path 1 and starts Path 2!
        sleepWallClock(600);
        sendClientCommand(context, cancelAndStartCmd);
        syncPackets(connection);
        context.waitTicks(3);
        PathBuildTask afterSecondConfirm = server.computeOnServer(s -> PathBuildQueue.getInstance().getActiveTask(uuid).orElse(null));
        assertTrue(path1Task.isCancelled(), "Second override confirm must cancel Path 1");
        assertTrue(afterSecondConfirm != null && afterSecondConfirm != path1Task,
                "Second override confirm must start Path 2 task");

        // Clean up Path 2
        runPlayerCommand(server, "pvl cancel");
        syncPackets(connection);
    }

    /**
     * S-14: Death/Respawn cancellation + Spectator & Adventure gamemode guards.
     */
    private static void testDeathRespawnAndGamemodeGuards(
            ClientGameTestContext context,
            TestServerContext server,
            TestServerConnection connection,
            int groundY
    ) {
        LOGGER.info("[Pavelet GameTest] S-14: Death/Respawn cancellation & Spectator/Adventure guards");
        prepareGrassArena(server, -10, 26, -10, 10, groundY);
        server.runCommand("gamemode survival @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl on");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");
        giveStoneRoadKit(server, connection);
        selectHotbarSlot(context, server, connection, 0);

        // Start active Survival build, then kill player and respawn
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 12.5, groundY, 0.5, new BlockPos(14, groundY, 0));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(3);

        UUID uuid = server.computeOnServer(s -> connection.getServerPlayer().getUUID());
        assertTrue(PathBuildQueue.getInstance().hasActiveTask(uuid), "Task must be active before death");

        server.runCommand("kill @a");
        context.waitForScreen(DeathScreen.class);
        context.waitTicks(25); // DeathScreen disables Respawn button for 20 ticks
        context.clickScreenButton("deathScreen.respawn");
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(4);

        assertFalse(PathBuildQueue.getInstance().hasActiveTask(uuid),
                "Active Survival build must be cancelled upon player respawn after death");
        assertFalse(ClientActiveBuildState.getInstance().isActive(),
                "3D active build guide must clear upon death/respawn");

        // Overworld <-> Nether real dimension transition: cancels active Overworld build, clears waypoints, & allows Nether plotting
        int netherGroundY = 120;
        server.runOnServer(mcServer -> {
            ServerLevel nether = mcServer.getLevel(Level.NETHER);
            assertTrue(nether != null, "Nether ServerLevel must exist");
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            for (int x = -4; x <= 16; x++) {
                for (int z = -4; z <= 4; z++) {
                    mpos.set(x, netherGroundY, z);
                    nether.setBlock(mpos, Blocks.NETHERRACK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = netherGroundY + 1; y <= netherGroundY + 4; y++) {
                        mpos.set(x, y, z);
                        nether.setBlock(mpos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    // Seal ceiling against overhead lava pockets in generated Nether terrain
                    mpos.set(x, netherGroundY + 5, z);
                    nether.setBlock(mpos, Blocks.NETHERRACK.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        });
        giveStoneRoadKit(server, connection);
        selectHotbarSlot(context, server, connection, 0);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, connection, 12.5, groundY, 0.5, new BlockPos(14, groundY, 0));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        syncPackets(connection);
        context.waitTicks(3);
        assertTrue(PathBuildQueue.getInstance().hasActiveTask(uuid), "Overworld build must be active before Nether teleport");

        server.runCommand("execute in minecraft:the_nether run tp @a 2.5 " + (netherGroundY + 1) + " 0.5");
        context.waitFor(c -> c.level != null && Level.NETHER.equals(c.level.dimension()), 200);
        connection.waitForChunksDownload();
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(3);

        assertEquals(Level.NETHER, server.computeOnServer(s -> connection.getServerPlayer().level().dimension()),
                "Player must now be in the Nether dimension");
        assertFalse(PathBuildQueue.getInstance().hasActiveTask(uuid),
                "Transitioning to Nether must cancel active Overworld path build");
        assertEquals(0, ClientWaypointSession.getInstance().size(),
                "Transitioning to Nether must clear Overworld waypoints");
        assertFalse(ClientActiveBuildState.getInstance().isActive(),
                "Transitioning to Nether must clear Overworld 3D active build guide");

        // Place 2 waypoints on Netherrack in the Nether and verify scanner & 3D Gizmos run cleanly without NPE
        selectHotbarSlot(context, server, connection, 0);
        placeWaypointByClick(context, server, connection, 2.5, netherGroundY, 0.5, new BlockPos(4, netherGroundY, 0));
        placeWaypointByClick(context, server, connection, 8.5, netherGroundY, 0.5, new BlockPos(10, netherGroundY, 0));
        assertEquals(2, ClientWaypointSession.getInstance().size(),
                "Player must be able to place waypoints on Netherrack in the Nether");

        // Return to Overworld -> Nether waypoints must clear cleanly
        server.runCommand("execute in minecraft:overworld run tp @a 0.5 " + (groundY + 1) + " 0.5");
        context.waitFor(c -> c.level != null && Level.OVERWORLD.equals(c.level.dimension()), 200);
        connection.waitForChunksDownload();
        context.waitForScreen(null);
        syncPackets(connection);
        context.waitTicks(3);
        assertEquals(Level.OVERWORLD, server.computeOnServer(s -> connection.getServerPlayer().level().dimension()),
                "Player must return to Overworld");
        assertEquals(0, ClientWaypointSession.getInstance().size(),
                "Returning to Overworld must clear Nether waypoints");

        // Spectator mode -> blocked completely
        runPlayerCommand(server, "pvl clear");
        server.runCommand("gamemode spectator @a");
        syncPackets(connection);
        context.waitTicks(2);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        assertEquals(0, ClientWaypointSession.getInstance().size(), "Spectator must not be able to place waypoints");

        // Adventure mode in FULL_SERVER -> blocked from placing waypoints
        server.runCommand("gamemode adventure @a");
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, connection, 0);
        context.waitTicks(2);
        placeWaypointByClick(context, server, connection, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        assertEquals(0, ClientWaypointSession.getInstance().size(),
                "Adventure mode must not be able to place waypoints in FULL_SERVER mode");

        // Restore survival cleanly
        server.runCommand("gamemode survival @a");
        syncPackets(connection);
    }

    private static BlockPos findBlockMatching(Map<BlockPos, BlockState> map, Predicate<BlockState> pred) {
        for (var entry : map.entrySet()) {
            if (pred.test(entry.getValue())) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static void aimAtPlannedBlock(
            ClientGameTestContext context,
            TestServerContext server,
            TestServerConnection connection,
            BlockPos targetPos
    ) {
        // Stand 1.5 blocks away on top of grass and look directly at targetPos center
        teleportPlayerAndAim(
                context, server, connection,
                targetPos.getX() + 0.5, targetPos.getY() + 1.0, targetPos.getZ() + 2.0,
                targetPos
        );
    }
}
