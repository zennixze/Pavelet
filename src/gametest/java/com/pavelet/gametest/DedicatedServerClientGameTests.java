package com.pavelet.gametest;

import com.pavelet.client.gui.PaveletGameplayTabHelper;
import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.data.preset.PresetDiskIO;
import com.pavelet.server.history.CreativePathHistoryManager;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

import static com.pavelet.gametest.CreativeAndSurvivalGameTests.giveStoneRoadKit;
import static com.pavelet.gametest.CreativeAndSurvivalGameTests.placeWaypointByClick;
import static com.pavelet.gametest.CreativeAndSurvivalGameTests.waitUntilBuildCompletes;
import static com.pavelet.gametest.GameTestSupport.*;

/**
 * Automates Session G Dedicated Server tests (M-03, M-04, M-07, M-08) using an in-process
 * real Minecraft Dedicated Server via {@link TestDedicatedServerContext}:
 * - M-04: Remote Server GUI read-only locking (Tab 1 Presets & all 11 rules across Tab 3 Gameplay pages 1/2 & 2/2)
 * - M-07: Console /pavelet reload preserves active waypoints, /pavelet config defaultTool sync,
 *         non-OP /pvl reload rejection, & deleted-preset fallback to rustic_dirt_path
 * - M-08: Spawn Protection skip for non-OP Survival + Unloaded Chunk All-or-Nothing Creative Undo safety
 * - M-03: Disconnect & reconnect handshake restores player preset & radius via SyncPlayerDataPayload
 */
public final class DedicatedServerClientGameTests {

    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-gametest-server");

    private DedicatedServerClientGameTests() {}

    public static void runDedicatedServerSuite(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] === Starting Session G: Dedicated Server (M-03, M-04, M-07, M-08) ===");

        Properties serverProps = new Properties();
        serverProps.setProperty("spawn-protection", "6");
        serverProps.setProperty("view-distance", "4");
        serverProps.setProperty("simulation-distance", "4");

        try (TestDedicatedServerContext server = context.worldBuilder().createServer(serverProps)) {
            // Connection #1: Remote GUI Lock + Console reload/defaultTool/non-OP/fallback + Spawn Protection & Unloaded Chunk
            try (TestConnectionHandle conn = TestConnectionHandle.connectDedicated(context, server)) {
                conn.waitForChunksDownload();
                syncPackets(conn);
                context.waitTicks(3);

                assertTrue(context.computeOnClient(PaveletGameplayTabHelper::isRemoteServerConnection),
                        "Connected dedicated server must be detected as remote (!isLocalServer)");
                assertTrue(PaveletServerState.isServerAuthoritative(),
                        "Dedicated Pavelet server must connect in FULL_SERVER mode");

                // M-04: Remote Server GUI Read-Only Locking + Personal Custom Presets (both enabled & disabled server rules)
                verifyRemoteGuiLocksAndSelectPreset(context, server, conn);

                // M-07: Console /pavelet reload, defaultTool, non-OP rejection, & deleted preset fallback
                verifyConsoleReloadNonOpAndFallback(context, server, conn);

                // M-08: Spawn Protection (non-OP Survival) & Unloaded Chunk All-or-Nothing (Creative Undo)
                verifySpawnProtectionAndUnloadedChunkUndo(context, server, conn);

                // Set deterministic preset & radius right before disconnect for M-03 reconnect handshake check
                runPlayerCommand(server, "pvl clear");
                runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
                runPlayerCommand(server, "pvl radius 4");
                syncPackets(conn);
                context.waitTicks(2);
            }

            // Wait briefly for disconnect cleanup on client
            context.waitTicks(3);
            assertEquals(0, ClientWaypointSession.getInstance().size(),
                    "Disconnecting from dedicated server must clear client waypoint session");

            // Connection #2 (M-03): Reconnect and assert SyncPlayerDataPayload restores preset & radius
            try (TestConnectionHandle conn2 = TestConnectionHandle.connectDedicated(context, server)) {
                conn2.waitForChunksDownload();
                syncPackets(conn2);
                context.waitTicks(3);

                PlayerPaveletData restored = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player));
                assertEquals(Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"), restored.activePreset(),
                        "Reconnect handshake must restore active preset pavelet:stone_cobble_road");
                assertEquals(4, restored.radiusOverride(),
                        "Reconnect handshake must restore radiusOverride = 4");
            }
        }

        LOGGER.info("[Pavelet GameTest] === Session G PASSED ===");
    }

    private static void verifyRemoteGuiLocksAndSelectPreset(
            ClientGameTestContext context,
            TestDedicatedServerContext server,
            TestConnectionHandle conn
    ) {
        LOGGER.info("[Pavelet GameTest] M-04: Verifying Remote Server read-only locks & Personal Custom Presets");

        // --- Part 1: Default server config (allowCustomPlayerPresets = true) ---
        // Server presets are read-only, + New & Copy remain active, and all 12 Gameplay rules are locked.
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        context.waitTicks(2);

        assertTrue(screenContainsText(context, "Server Preset (read-only): Click Copy to customize"),
                "Remote server Tab 1 with allowCustomPlayerPresets=true must show Server Preset read-only banner");
        assertTrue(isButtonActive(context, "+ New"), "Remote server with allowCustomPlayerPresets=true must allow + New");
        assertTrue(isButtonActive(context, "Copy"), "Remote server with allowCustomPlayerPresets=true must allow Copy");
        assertFalse(isButtonActive(context, "Reset"), "Remote server must lock Reset button on server built-in preset");
        assertFalse(isSliderActive(context, "Radius:"), "Remote server must lock preset Radius slider on server preset");
        assertFalse(isSliderActive(context, "Jitter:"), "Remote server must lock preset Jitter slider on server preset");

        // Copy Stone Cobble Road into an editable personal preset and add a non-terrain block (deepslate_bricks) to its palette
        clickButtonContaining(context, "Stone Cobble Road");
        clickButtonExact(context, "Copy");
        assertTrue(screenContainsText(context, "Personal Preset (editable, synced to server)"),
                "Copied personal preset on remote server must show editable synced banner");
        assertTrue(isSliderActive(context, "Radius:"), "Personal preset Radius slider must be editable");
        assertTrue(isSliderActive(context, "Jitter:"), "Personal preset Jitter slider must be editable");
        assertTrue(isButtonActive(context, "Delete"), "Personal preset Delete button must be active");
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            List<EditBox> boxes = getEditBoxes(screen);
            assertTrue(!boxes.isEmpty(), "Presets tab must contain New Block EditBox");
            boxes.get(boxes.size() - 1).setValue("minecraft:deepslate_bricks");
        });
        context.waitTick();
        clickButtonExact(context, "+ Add");

        // Tab 3 Gameplay Page 1/2: 5 server rules locked, Default Radius slider active
        clickButtonContaining(context, "Gameplay");
        assertTrue(screenContainsText(context, "Remote Server: Synced server rules (read-only)"),
                "Remote server Tab 3 must display yellow synced rules banner");
        assertTrue(isSliderActive(context, "Default Radius"), "Default Radius must remain editable on remote server");
        assertFalse(isButtonActive(context, "Require Survival Materials"), "Require Survival Materials must be locked");
        assertFalse(isButtonActive(context, "Consume Tool Durability"), "Consume Tool Durability must be locked");
        assertFalse(isSliderActive(context, "Ticks Per Batch"), "Ticks Per Batch must be locked");
        assertFalse(isSliderActive(context, "Max Segment Length"), "Max Segment Length must be locked");
        assertFalse(isSliderActive(context, "Max Total Path Length"), "Max Total Path Length must be locked");

        // Tab 3 Gameplay Page 2/2: remaining 7 server rules all locked (total 12 server rules!)
        clickButtonExact(context, "▶");
        assertFalse(isButtonActive(context, "Survival Proximity Mode"), "Survival Proximity Mode must be locked");
        assertFalse(isButtonActive(context, "Require Correct Tool Type"), "Require Correct Tool Type must be locked");
        assertFalse(isSliderActive(context, "Survival Reach Distance"), "Survival Reach Distance must be locked");
        assertFalse(isSliderActive(context, "Survival Blocks Per Second"), "Survival Blocks Per Second must be locked");
        assertFalse(isButtonActive(context, "Protect Core Zone"), "Protect Core Zone must be locked");
        assertFalse(isButtonActive(context, "Survival Auto-Build"), "Survival Auto-Build must be locked");
        assertFalse(isButtonActive(context, "Custom Player Presets"), "Custom Player Presets must be locked");
        captureScreenshot(context, "12_gui_remote_server_locked");

        // Save & Apply -> saves personal preset locally & syncs to dedicated server via SyncCustomPresetPayload
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(conn);
        context.waitTicks(3);

        Identifier personalPresetId = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset());
        assertTrue(personalPresetId != null && personalPresetId.getPath().contains("stone_cobble_road_copy"),
                "Personal preset copy must sync as activePreset on dedicated server, got " + personalPresetId);
        assertTrue(PathPresetManager.isPersonalLocalPreset(personalPresetId),
                "Copied preset must be tracked in personal local preset store");
        assertFalse(PathPresetManager.hasPreset(personalPresetId),
                "Personal preset must NOT pollute server-side PathPresetManager.PRESETS");

        // Build with the personal preset in Creative over grass + deepslate_bricks + stone_bricks + farmland:
        // grass must be paved, while deepslate_bricks, stone_bricks (both in palette!), and farmland must remain UNTOUCHED
        int groundY = server.computeOnServer(s -> conn.getServerPlayer().blockPosition().below().getY());
        prepareGrassArena(server, 28, 48, -6, 6, groundY);
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            for (int x = 34; x <= 36; x++) {
                for (int z = -2; z <= 2; z++) {
                    level.setBlock(new BlockPos(x, groundY, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
                }
            }
            var moistFarmland = Blocks.FARMLAND.defaultBlockState()
                    .setValue(BlockStateProperties.MOISTURE, 7);
            for (int z = -2; z <= 2; z++) {
                level.setBlock(new BlockPos(37, groundY, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                level.setBlock(new BlockPos(38, groundY, z), moistFarmland, 3);
            }
            ServerPlayer sp = conn.getServerPlayer();
            sp.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            sp.getInventory().setSelectedSlot(0);
        });
        server.runCommand("gamemode creative @a");
        runPlayerCommand(server, "pvl on");
        runPlayerCommand(server, "pvl radius 2");
        selectHotbarSlot(context, server, conn, 0);

        placeWaypointByClick(context, server, conn, 29.5, groundY, 0.5, new BlockPos(31, groundY, 0));
        placeWaypointByClick(context, server, conn, 44.5, groundY, 0.5, new BlockPos(43, groundY, 0));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        waitUntilBuildCompletes(context, server, conn);

        int pavedGrass = countBlocks(server, 30, 33, -2, 2, groundY, s -> !s.is(Blocks.GRASS_BLOCK));
        int intactDeepslateBricks = countBlocks(server, 34, 36, -2, 2, groundY, s -> s.is(Blocks.DEEPSLATE_BRICKS));
        int intactStoneBricks = countBlocks(server, 37, 37, -2, 2, groundY, s -> s.is(Blocks.STONE_BRICKS));
        int intactFarmland = countBlocks(server, 38, 38, -2, 2, groundY, s -> s.is(Blocks.FARMLAND));
        assertTrue(pavedGrass >= 4, "Personal preset must pave natural grass terrain on dedicated server, got " + pavedGrass);
        assertEquals(15, intactDeepslateBricks,
                "Personal preset strict-terrain mode must NEVER overwrite player deepslate_bricks structures even when in palette");
        assertEquals(5, intactStoneBricks,
                "Cleaned #c:stones / #pavelet:natural_terrains must NEVER overwrite player stone_bricks structures");
        assertEquals(5, intactFarmland,
                "Cleaned #c:soils / isProtectedStructure must NEVER overwrite player farmland");

        // Delete the temporary personal preset via GUI (auto-selected as activePreset) so local config dir stays clean
        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        context.waitTicks(2);
        assertTrue(screenContainsText(context, "Personal Preset (editable, synced to server)"),
                "Reopening GUI with active personal preset must auto-select it as editable");
        clickButtonExact(context, "Delete");
        context.waitForScreen(ConfirmScreen.class);
        clickButtonExact(context, "Delete");
        context.waitForScreen(PaveletPresetScreen.class);
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(conn);
        context.waitTicks(2);
        assertFalse(PathPresetManager.hasClientPreset(personalPresetId),
                "Deleted personal preset must be removed from client store and disk");

        // --- Part 2: Server disables allowCustomPlayerPresets = false -> full read-only lock ---
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.allowCustomPlayerPresets = false;
            PaveletConfig.save();
        });
        server.runCommand("pavelet reload");
        syncPackets(conn);
        context.waitTicks(3);

        context.setScreen(() -> new PaveletPresetScreen(null));
        context.waitForScreen(PaveletPresetScreen.class);
        context.waitTicks(2);

        assertTrue(screenContainsText(context, "Remote Server: Presets are read-only"),
                "Remote server Tab 1 with allowCustomPlayerPresets=false must show full read-only banner");
        assertFalse(isButtonActive(context, "+ New"), "allowCustomPlayerPresets=false must lock + New button");
        assertFalse(isButtonActive(context, "Copy"), "allowCustomPlayerPresets=false must lock Copy button");
        assertFalse(isButtonActive(context, "Reset"), "allowCustomPlayerPresets=false must lock Reset button");
        assertFalse(isSliderActive(context, "Radius:"), "allowCustomPlayerPresets=false must lock preset Radius slider");
        assertFalse(isSliderActive(context, "Jitter:"), "allowCustomPlayerPresets=false must lock preset Jitter slider");

        // Select Stone Cobble Road (still permitted) & adjust Default Radius to 4
        clickButtonContaining(context, "Stone Cobble Road");
        clickButtonContaining(context, "Gameplay");
        setSliderFraction(context, "Default Radius", 0.75);
        clickButtonExact(context, "Save & Apply");
        context.waitForScreen(null);
        syncPackets(conn);
        context.waitTicks(2);

        PlayerPaveletData synced = context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player));
        assertEquals(Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"), synced.activePreset(),
                "Selecting Stone Cobble Road on remote server must sync activePreset");
        assertEquals(4, synced.radiusOverride(),
                "Adjusting Default Radius on remote server must sync radiusOverride = 4");

        // Restore allowCustomPlayerPresets = true for remaining suite
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.allowCustomPlayerPresets = true;
            PaveletConfig.save();
        });
        server.runCommand("pavelet reload");
        syncPackets(conn);
        context.waitTicks(2);
    }

    private static void verifyConsoleReloadNonOpAndFallback(
            ClientGameTestContext context,
            TestDedicatedServerContext server,
            TestConnectionHandle conn
    ) {
        LOGGER.info("[Pavelet GameTest] M-07: Verifying console reload, defaultTool, non-OP rejection & deleted preset fallback");
        int groundY = server.computeOnServer(s -> conn.getServerPlayer().blockPosition().below().getY());
        prepareGrassArena(server, -10, 20, -10, 10, groundY);

        server.runCommand("gamemode creative @a");
        runPlayerCommand(server, "pvl on");
        server.runOnServer(mcServer -> {
            ServerPlayer player = conn.getServerPlayer();
            mcServer.getPlayerList().deop(player.nameAndId());
            player.getInventory().setItem(0, new ItemStack(Items.WOODEN_SHOVEL));
            player.getInventory().setSelectedSlot(0);
        });
        selectHotbarSlot(context, server, conn, 0);

        // Place 2 active waypoints on dedicated server
        placeWaypointByClick(context, server, conn, 0.5, groundY, 0.5, new BlockPos(2, groundY, 0));
        placeWaypointByClick(context, server, conn, 6.5, groundY, 0.5, new BlockPos(8, groundY, 0));
        assertEquals(2, ClientWaypointSession.getInstance().size(), "Player must have 2 active waypoints before reload");

        // Non-OP player attempting /pvl reload directly via client connection must be rejected
        clearClientChat(context);
        sendClientCommand(context, "pvl reload");
        syncPackets(conn);
        context.waitTicks(3);
        assertFalse(chatContainsText(context, "reloaded"),
                "Non-OP player must be rejected when running /pvl reload");

        // Execute console-level admin commands (non-player source!)
        server.runCommand("pavelet config defaultTool minecraft:iron_shovel");
        server.runCommand("pavelet reload");
        syncPackets(conn);
        context.waitTicks(3);

        assertEquals(2, ClientWaypointSession.getInstance().size(),
                "Console /pavelet reload must preserve active player waypoints");
        assertEquals("minecraft:iron_shovel", PaveletServerState.getSyncedServerConfig().defaultTool(),
                "Console /pavelet config defaultTool must sync updated default tool to clients");

        // Restore default tool cleanly
        server.runCommand("pavelet config defaultTool minecraft:wooden_shovel");
        syncPackets(conn);

        // Deleted active preset fallback: save temp custom preset -> select it -> delete JSON file -> console reload -> falls back to rustic_dirt_path
        Identifier tempPresetId = Identifier.fromNamespaceAndPath("pavelet", "temp_deleted_road");
        server.runOnServer(mcServer -> {
            PathPreset tempPreset = new PathPreset(
                    tempPresetId,
                    1,
                    "Temp Deleted Road",
                    "preset.pavelet.temp_deleted_road",
                    12345L,
                    2,
                    0.15,
                    0.25,
                    "#pavelet:natural_terrains",
                    Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                    true,
                    true,
                    List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "cobblestone"), 100.0, PlacementZone.ANY))
            );
            assertTrue(PresetDiskIO.savePresetToConfig(tempPreset), "Saving temp custom preset JSON must succeed");
        });
        server.runCommand("pavelet reload");
        runPlayerCommand(server, "pvl preset " + tempPresetId);
        syncPackets(conn);
        context.waitTicks(2);
        assertEquals(tempPresetId,
                context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset()),
                "Player must actively select temp_deleted_road before deletion");

        server.runOnServer(mcServer -> {
            try {
                Path presetFile = PresetDiskIO.getConfigPresetsDir().resolve("temp_deleted_road.json");
                assertTrue(Files.deleteIfExists(presetFile), "Temp custom preset JSON must be deleted from disk");
            } catch (Exception e) {
                throw new RuntimeException("Failed deleting temp preset JSON", e);
            }
        });
        server.runCommand("pavelet reload");
        syncPackets(conn);
        context.waitTicks(3);

        assertEquals(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                context.computeOnClient(c -> ClientInteractionHandler.getPlayerData(c.player).activePreset()),
                "Reloading after active preset file deletion must fall back to pavelet:rustic_dirt_path");
        assertFalse(PathPresetManager.hasPreset(tempPresetId),
                "Deleted preset must no longer exist in PathPresetManager after reload");
    }

    /**
     * M-08: Dedicated server Spawn Protection (non-OP Survival skip) & Unloaded Chunk All-or-Nothing (Creative Undo).
     */
    private static void verifySpawnProtectionAndUnloadedChunkUndo(
            ClientGameTestContext context,
            TestDedicatedServerContext server,
            TestConnectionHandle conn
    ) {
        LOGGER.info("[Pavelet GameTest] M-08: Verifying Spawn Protection skip & Unloaded Chunk All-or-Nothing Undo");

        // Configure dummy OP so vanilla DedicatedServer spawn protection activates for non-OP Player0
        BlockPos spawnPos = server.computeOnServer(mcServer -> {
            if (mcServer instanceof DedicatedServer dedicated) {
                dedicated.setSpawnProtectionRadius(6);
            }
            mcServer.getPlayerList().op(new NameAndId(UUID.randomUUID(), "DummyAdmin"));
            mcServer.getPlayerList().deop(conn.getServerPlayer().nameAndId());
            return mcServer.overworld().getRespawnData().pos();
        });
        int spawnX = spawnPos.getX();
        int spawnZ = spawnPos.getZ();
        int spawnY = server.computeOnServer(s -> conn.getServerPlayer().blockPosition().below().getY());

        prepareGrassArena(server, spawnX - 6, spawnX + 18, spawnZ - 6, spawnZ + 6, spawnY);

        // Verify vanilla spawn protection is genuinely active at spawnX and inactive at spawnX + 11
        boolean insideProtected = server.computeOnServer(s ->
                s.isUnderSpawnProtection(s.overworld(), new BlockPos(spawnX, spawnY, spawnZ), conn.getServerPlayer()));
        boolean outsideProtected = server.computeOnServer(s ->
                s.isUnderSpawnProtection(s.overworld(), new BlockPos(spawnX + 11, spawnY, spawnZ), conn.getServerPlayer()));
        assertTrue(insideProtected, "Spawn center must be under vanilla spawn protection for non-OP player");
        assertFalse(outsideProtected, "Position 11 blocks from spawn must be outside spawn protection");

        // Part A: Non-OP Survival path overlapping spawn protection -> inside untouched, outside built
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = false;
            cfg.ticksPerBatch = 50;
            PaveletConfig.save();
        });
        server.runCommand("gamemode survival @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl preset pavelet:stone_cobble_road");
        runPlayerCommand(server, "pvl radius 1");
        giveStoneRoadKit(server, conn);
        selectHotbarSlot(context, server, conn, 0);

        placeWaypointByClick(context, server, conn, spawnX - 1.5, spawnY, spawnZ + 0.5, new BlockPos(spawnX, spawnY, spawnZ));
        placeWaypointByClick(context, server, conn, spawnX + 13.5, spawnY, spawnZ + 0.5, new BlockPos(spawnX + 12, spawnY, spawnZ));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        waitUntilBuildCompletes(context, server, conn);

        int mutatedInsideSpawn = countBlocks(server, spawnX - 2, spawnX + 4, spawnZ - 2, spawnZ + 2, spawnY, s -> !s.is(Blocks.GRASS_BLOCK));
        int mutatedOutsideSpawn = countBlocks(server, spawnX + 7, spawnX + 13, spawnZ - 2, spawnZ + 2, spawnY, s -> !s.is(Blocks.GRASS_BLOCK));
        assertEquals(0, mutatedInsideSpawn,
                "Non-OP Survival path build must not modify any blocks inside spawn protection");
        assertTrue(mutatedOutsideSpawn >= 4,
                "Non-OP Survival path build must still build blocks outside spawn protection, got " + mutatedOutsideSpawn);

        // Part B: Creative build far outside spawn chunks -> teleport 600 blocks away -> chunk unloads -> /pvl undo path rejected All-or-Nothing
        int farX = spawnX + 300;
        int farZ = spawnZ + 300;
        server.runCommand("gamemode creative @a");
        runPlayerCommand(server, "pvl clear");
        runPlayerCommand(server, "pvl radius 1");
        teleportPlayerAndAim(context, server, conn, farX - 2.5, spawnY + 1, farZ + 0.5, null);
        conn.waitForChunksDownload();
        prepareGrassArena(server, farX - 4, farX + 14, farZ - 4, farZ + 4, spawnY);

        placeWaypointByClick(context, server, conn, farX - 1.5, spawnY, farZ + 0.5, new BlockPos(farX, spawnY, farZ));
        placeWaypointByClick(context, server, conn, farX + 11.5, spawnY, farZ + 0.5, new BlockPos(farX + 10, spawnY, farZ));
        sleepWallClock(600);
        runPlayerCommand(server, "pvl confirm");
        waitUntilBuildCompletes(context, server, conn);

        UUID playerUuid = server.computeOnServer(s -> conn.getServerPlayer().getUUID());
        int undoCountBefore = CreativePathHistoryManager.getInstance().getUndoCount(playerUuid);
        assertTrue(undoCountBefore >= 1, "Creative build at far coordinates must record undo history");
        assertTrue(countBlocks(server, farX - 1, farX + 11, farZ - 2, farZ + 2, spawnY, s -> !s.is(Blocks.GRASS_BLOCK)) >= 8,
                "Creative build at far coordinates must place >= 8 blocks");

        // Teleport 700 blocks further away so the path chunk genuinely unloads on the server
        BlockPos pathCheckPos = new BlockPos(farX + 5, spawnY, farZ);
        teleportPlayerAndAim(context, server, conn, farX + 700.5, spawnY + 2, farZ + 700.5, null);
        waitForServerCondition(context, server, mcServer -> !mcServer.overworld().hasChunkAt(pathCheckPos), 400);
        assertFalse(server.computeOnServer(s -> s.overworld().hasChunkAt(pathCheckPos)),
                "Path chunk must be unloaded after teleporting 700 blocks away");

        // Execute /pvl undo path while chunk is unloaded -> must be rejected All-or-Nothing without popping history stack
        clearClientChat(context);
        runPlayerCommand(server, "pvl undo path");
        syncPackets(conn);
        context.waitTicks(3);

        assertEquals(undoCountBefore, CreativePathHistoryManager.getInstance().getUndoCount(playerUuid),
                "Unloaded-chunk Creative undo rejection must preserve undo history stack intact (All-or-Nothing)");
        String undoFeedback = getHudOverlayText(context).toLowerCase(Locale.ROOT);
        assertTrue(undoFeedback.contains("unloaded") || chatContainsText(context, "unloaded"),
                "Unloaded-chunk undo rejection must notify player with clear message, got HUD='" + undoFeedback + "'");

        // Restore server defaults & return player near spawn
        server.runOnServer(mcServer -> {
            PaveletConfig cfg = PaveletConfig.getInstance();
            cfg.survivalProximityMode = true;
            PaveletConfig.save();
        });
        teleportPlayerAndAim(context, server, conn, spawnX + 8.5, spawnY + 1, spawnZ + 0.5, null);
    }
}
