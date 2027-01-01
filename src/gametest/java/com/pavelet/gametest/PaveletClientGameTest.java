package com.pavelet.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static com.pavelet.gametest.GameTestSupport.TestConnectionHandle;
import static com.pavelet.gametest.GameTestSupport.resetConfigDefaults;
import static com.pavelet.gametest.GameTestSupport.syncPackets;

/**
 * Main Fabric Client GameTest entrypoint for Pavelet.
 * Executes end-to-end tests inside a live Minecraft client across:
 * 1. Session A: Main Menu & 4-Tab Native GUI + BlockPickerScreen
 * 2. Sessions B-E: Singleplayer Creative, Survival, Visual Blueprint Mode, and Lifecycle Safety
 * 3. Session G: Real in-process Dedicated Server remote locks, console reload, and reconnect handshake
 */
public final class PaveletClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LoggerFactory.getLogger("pavelet-gametest");

    @Override
    public void runTest(ClientGameTestContext context) {
        LOGGER.info("[Pavelet GameTest] Starting full Fabric Client GameTest suite...");

        // 1. Session A: Main Menu & 4-Tab Native GUI (out-of-world)
        GuiClientGameTests.runMainMenuGuiSuite(context);

        // 2. Sessions B, C, D, E: Singleplayer flat world
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            TestServerContext server = singleplayer.getServer();
            TestConnectionHandle connection = TestConnectionHandle.fromSingleplayer(context, server, singleplayer);
            connection.waitForChunksRender();
            syncPackets(connection);

            int groundY = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().below().getY());
            LOGGER.info("[Pavelet GameTest] Singleplayer flat world ready (groundY={})", groundY);

            try {
                CreativeAndSurvivalGameTests.runCreativeAndSurvivalSuites(context, server, connection, groundY);
                BlueprintAndLifecycleGameTests.runBlueprintAndLifecycleSuites(context, server, connection, groundY);
            } catch (Throwable t) {
                LOGGER.error("[Pavelet GameTest] Singleplayer suite failed before close()", t);
                throw t;
            }
        }

        // Reset defaults cleanly before Dedicated Server suite
        resetConfigDefaults(context);
        context.waitTicks(2);

        // 3. Session G: Dedicated Server (remote GUI read-only locks, console reload, reconnect handshake)
        DedicatedServerClientGameTests.runDedicatedServerSuite(context);

        LOGGER.info("[Pavelet GameTest] ALL CLIENT GAMETEST SUITES PASSED!");
    }
}
