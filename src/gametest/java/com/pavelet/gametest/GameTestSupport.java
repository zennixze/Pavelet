package com.pavelet.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.compat.ClientCompat;
import com.pavelet.config.PaveletConfig;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
//? if >=26.2 {
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
//?} else {
/*import net.fabricmc.fabric.api.client.gametest.v1.context.TestClientLevelContext;
*///?}
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
//? if >=26.2 {
import net.minecraft.client.gui.Hud;
//?} else {
/*import net.minecraft.client.gui.Gui;
*///?}
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Shared assertion, UI inspection, HUD reflection, and deterministic world setup utilities
 * for Pavelet's Fabric Client GameTest suite.
 */
public final class GameTestSupport {

    private static Field hudOverlayMessageField;
    private static Field screenRenderablesField;

    private GameTestSupport() {}

    // Assertions

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Assertion failed: " + message);
        }
    }

    public static void assertFalse(boolean condition, String message) {
        if (condition) {
            throw new AssertionError("Assertion failed (expected false): " + message);
        }
    }

    public static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + " - expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void assertContains(String haystack, String needle, String message) {
        String cleanHaystack = stripFormatting(haystack);
        String cleanNeedle = stripFormatting(needle);
        if (cleanHaystack == null || !cleanHaystack.contains(cleanNeedle)) {
            throw new AssertionError(message + " - expected text containing <" + cleanNeedle
                    + "> but got <" + cleanHaystack + ">");
        }
    }

    public static String stripFormatting(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("§.", "");
    }

    public static void sleepWallClock(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Screen & Widget Helpers

    @SuppressWarnings("unchecked")
    public static List<Renderable> getScreenRenderables(Screen screen) {
        if (screen == null) {
            return List.of();
        }
        try {
            if (screenRenderablesField == null) {
                screenRenderablesField = Screen.class.getDeclaredField("renderables");
                screenRenderablesField.setAccessible(true);
            }
            List<Renderable> list = (List<Renderable>) screenRenderablesField.get(screen);
            return list != null ? List.copyOf(list) : List.of();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to inspect Screen.renderables", e);
        }
    }

    public static List<AbstractWidget> getInteractiveWidgets(Screen screen) {
        if (screen == null) {
            return List.of();
        }
        List<AbstractWidget> widgets = new ArrayList<>();
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget) {
                widgets.add(widget);
            }
        }
        return widgets;
    }

    public static List<String> getAllScreenTexts(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            if (screen == null) {
                return List.<String>of();
            }
            List<String> texts = new ArrayList<>();
            for (Renderable r : getScreenRenderables(screen)) {
                if (r instanceof StringWidget sw) {
                    texts.add(stripFormatting(sw.getMessage().getString()));
                } else if (r instanceof AbstractWidget aw) {
                    texts.add(stripFormatting(aw.getMessage().getString()));
                }
            }
            for (AbstractWidget w : getInteractiveWidgets(screen)) {
                String msg = stripFormatting(w.getMessage().getString());
                if (!texts.contains(msg)) {
                    texts.add(msg);
                }
            }
            return texts;
        });
    }

    public static boolean screenContainsText(ClientGameTestContext context, String substring) {
        String cleanNeedle = stripFormatting(substring);
        for (String text : getAllScreenTexts(context)) {
            if (text.contains(cleanNeedle)) {
                return true;
            }
        }
        return false;
    }

    public static Button findButton(Screen screen, Predicate<String> labelPredicate) {
        for (AbstractWidget widget : getInteractiveWidgets(screen)) {
            if (widget instanceof Button button) {
                String clean = stripFormatting(button.getMessage().getString()).trim();
                if (labelPredicate.test(clean)) {
                    return button;
                }
            }
        }
        return null;
    }

    public static void clickButtonContaining(ClientGameTestContext context, String substring) {
        String needle = stripFormatting(substring);
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen != null, "Expected an open screen when clicking button containing '" + needle + "'");
            Button button = findButton(screen, label -> label.contains(needle));
            assertTrue(button != null, "Button containing '" + needle + "' not found on "
                    + screen.getClass().getSimpleName() + "; available buttons: " + listButtonLabels(screen));
            assertTrue(button.active, "Button '" + stripFormatting(button.getMessage().getString()) + "' is inactive!");
            button.onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        });
        context.waitTick();
    }

    public static void clickButtonExact(ClientGameTestContext context, String exactLabel) {
        String target = stripFormatting(exactLabel).trim();
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen != null, "Expected an open screen when clicking exact button '" + target + "'");
            Button button = findButton(screen, label -> label.equals(target));
            assertTrue(button != null, "Exact button '" + target + "' not found on "
                    + screen.getClass().getSimpleName() + "; available buttons: " + listButtonLabels(screen));
            assertTrue(button.active, "Button '" + target + "' is inactive!");
            button.onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        });
        context.waitTick();
    }

    public static List<Button> findButtonsExactSortedByX(Screen screen, String exactLabel) {
        String target = stripFormatting(exactLabel).trim();
        List<Button> matches = new ArrayList<>();
        for (AbstractWidget widget : getInteractiveWidgets(screen)) {
            if (widget instanceof Button button) {
                if (stripFormatting(button.getMessage().getString()).trim().equals(target)) {
                    matches.add(button);
                }
            }
        }
        matches.sort(Comparator.comparingInt(AbstractWidget::getX));
        return matches;
    }

    public static void clickButtonExactByXOrder(ClientGameTestContext context, String exactLabel, int xIndex) {
        String target = stripFormatting(exactLabel).trim();
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen != null, "Expected an open screen when clicking exact button '" + target + "'");
            List<Button> matches = findButtonsExactSortedByX(screen, target);
            assertTrue(xIndex >= 0 && xIndex < matches.size(),
                    "Expected at least " + (xIndex + 1) + " button(s) labeled '" + target + "', found " + matches.size());
            Button button = matches.get(xIndex);
            assertTrue(button.active, "Button '" + target + "' #" + xIndex + " is inactive!");
            button.onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
        });
        context.waitTick();
    }

    public static boolean isButtonActive(ClientGameTestContext context, String substring) {
        String needle = stripFormatting(substring);
        return context.computeOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            if (screen == null) {
                return false;
            }
            Button button = findButton(screen, label -> label.contains(needle));
            assertTrue(button != null, "Button containing '" + needle + "' not found; available: " + listButtonLabels(screen));
            return button.active;
        });
    }

    public static boolean isSliderActive(ClientGameTestContext context, String substring) {
        String needle = stripFormatting(substring);
        return context.computeOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen != null, "Expected open screen for slider '" + needle + "'");
            AbstractSliderButton slider = findSlider(screen, needle);
            assertTrue(slider != null, "Slider containing '" + needle + "' not found");
            return slider.active;
        });
    }

    public static AbstractSliderButton findSlider(Screen screen, String labelSubstring) {
        String needle = stripFormatting(labelSubstring);
        for (AbstractWidget widget : getInteractiveWidgets(screen)) {
            if (widget instanceof AbstractSliderButton slider) {
                String clean = stripFormatting(slider.getMessage().getString());
                if (clean.contains(needle)) {
                    return slider;
                }
            }
        }
        return null;
    }

    public static void setSliderFraction(ClientGameTestContext context, String labelSubstring, double fraction) {
        double clamped = Math.clamp(fraction, 0.0, 1.0);
        context.runOnClient(client -> {
            Screen screen = ClientCompat.getScreen(client);
            assertTrue(screen != null, "Expected open screen when adjusting slider '" + labelSubstring + "'");
            AbstractSliderButton slider = findSlider(screen, labelSubstring);
            assertTrue(slider != null, "Slider containing '" + labelSubstring + "' not found");
            assertTrue(slider.active, "Slider '" + labelSubstring + "' is inactive!");
            double clickX = slider.getX() + 4.0 + clamped * Math.max(1.0, slider.getWidth() - 8.0);
            double clickY = slider.getY() + slider.getHeight() / 2.0;
            slider.onClick(new MouseButtonEvent(clickX, clickY, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
        });
        context.waitTick();
    }

    public static List<EditBox> getEditBoxes(Screen screen) {
        List<EditBox> boxes = new ArrayList<>();
        for (AbstractWidget widget : getInteractiveWidgets(screen)) {
            if (widget instanceof EditBox box) {
                boxes.add(box);
            }
        }
        return boxes;
    }

    public static List<String> listButtonLabels(Screen screen) {
        List<String> labels = new ArrayList<>();
        for (AbstractWidget widget : getInteractiveWidgets(screen)) {
            if (widget instanceof Button button) {
                labels.add(stripFormatting(button.getMessage().getString()) + (button.active ? "" : " [disabled]"));
            }
        }
        return labels;
    }

    // HUD Reflection Helpers

    public static String getHudOverlayText(ClientGameTestContext context) {
        return context.computeOnClient(GameTestSupport::readOverlayMessageOnClient);
    }

    public static String readOverlayMessageOnClient(Minecraft client) {
        if (client == null || client.gui == null) {
            return "";
        }
        try {
            //? if >=26.2 {
            if (client.gui.hud == null) {
                return "";
            }
            if (hudOverlayMessageField == null) {
                hudOverlayMessageField = Hud.class.getDeclaredField("overlayMessageString");
                hudOverlayMessageField.setAccessible(true);
            }
            Component comp = (Component) hudOverlayMessageField.get(client.gui.hud);
            //?} else {
            /*if (hudOverlayMessageField == null) {
                hudOverlayMessageField = Gui.class.getDeclaredField("overlayMessageString");
                hudOverlayMessageField.setAccessible(true);
            }
            Component comp = (Component) hudOverlayMessageField.get(client.gui);
            *///?}
            return comp != null ? stripFormatting(comp.getString()) : "";
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to read overlayMessageString", e);
        }
    }

    public static String waitForHudContaining(ClientGameTestContext context, String expectedSubstring, int maxTicks) {
        String needle = stripFormatting(expectedSubstring);
        for (int i = 0; i < maxTicks; i++) {
            String current = getHudOverlayText(context);
            if (current.contains(needle)) {
                return current;
            }
            context.waitTick();
        }
        String last = getHudOverlayText(context);
        throw new AssertionError("Timed out waiting for HUD overlay containing <" + needle
                + ">; last overlay was <" + last + ">");
    }

    public static void clearHudLockout(ClientGameTestContext context) {
        context.runOnClient(client -> PaveletHudOverlay.setNotificationExpiry(0L));
    }

    // World & Server Synchronization Helpers

    /**
     * Unified connection handle bridging Fabric Client GameTest API differences between 26.1 and 26.2+.
     */
    public static final class TestConnectionHandle implements AutoCloseable {
        //? if >=26.2 {
        private final TestServerConnection connection;
        private final AutoCloseable closeable;

        private TestConnectionHandle(TestServerConnection connection, AutoCloseable closeable) {
            this.connection = connection;
            this.closeable = closeable;
        }

        public static TestConnectionHandle fromSingleplayer(
                ClientGameTestContext context,
                TestServerContext server,
                TestSingleplayerContext singleplayer
        ) {
            return new TestConnectionHandle(singleplayer.getConnection(), null);
        }

        public static TestConnectionHandle connectDedicated(
                ClientGameTestContext context,
                TestDedicatedServerContext server
        ) {
            TestDedicatedServerConnection conn = server.connect();
            return new TestConnectionHandle(conn, conn);
        }

        public void waitForChunksRender() {
            this.connection.waitForChunksRender();
        }

        public void waitForChunksDownload() {
            this.connection.waitForChunksDownload();
        }

        public void syncPackets() {
            this.connection.waitForServerboundPackets();
            this.connection.waitForClientboundPackets();
        }

        public ServerPlayer getServerPlayer() {
            return this.connection.getServerPlayer();
        }

        @Override
        public void close() {
            if (this.closeable != null) {
                try {
                    this.closeable.close();
                } catch (Exception e) {
                    throw new RuntimeException("Failed closing dedicated server connection", e);
                }
            }
        }
        //?} else {
        /*private final ClientGameTestContext context;
        private final MinecraftServer mcServer;
        private final TestClientLevelContext clientLevel;
        private final AutoCloseable closeable;

        private TestConnectionHandle(
                ClientGameTestContext context,
                MinecraftServer mcServer,
                TestClientLevelContext clientLevel,
                AutoCloseable closeable
        ) {
            this.context = context;
            this.mcServer = mcServer;
            this.clientLevel = clientLevel;
            this.closeable = closeable;
        }

        public static TestConnectionHandle fromSingleplayer(
                ClientGameTestContext context,
                TestServerContext server,
                TestSingleplayerContext singleplayer
        ) {
            MinecraftServer mcServer = server.computeOnServer(s -> s);
            return new TestConnectionHandle(context, mcServer, singleplayer.getClientLevel(), null);
        }

        public static TestConnectionHandle connectDedicated(
                ClientGameTestContext context,
                TestDedicatedServerContext server
        ) {
            TestServerConnection conn = server.connect();
            MinecraftServer mcServer = server.computeOnServer(s -> s);
            return new TestConnectionHandle(context, mcServer, conn.getClientLevel(), conn);
        }

        public void waitForChunksRender() {
            this.clientLevel.waitForChunksRender();
        }

        public void waitForChunksDownload() {
            this.clientLevel.waitForChunksDownload();
        }

        public void syncPackets() {
            this.context.waitTicks(3);
        }

        public ServerPlayer getServerPlayer() {
            List<ServerPlayer> players = this.mcServer.getPlayerList().getPlayers();
            assertTrue(!players.isEmpty(), "Expected at least one connected ServerPlayer");
            return players.getFirst();
        }

        @Override
        public void close() {
            if (this.closeable != null) {
                try {
                    this.closeable.close();
                } catch (Exception e) {
                    throw new RuntimeException("Failed closing dedicated server connection", e);
                }
            }
        }
        *///?}
    }

    public static void syncPackets(TestConnectionHandle connection) {
        connection.syncPackets();
    }

    public static void waitForServerCondition(
            ClientGameTestContext context,
            TestServerContext server,
            Predicate<MinecraftServer> condition,
            int maxTicks
    ) {
        //? if >=26.2 {
        server.waitFor(condition, maxTicks);
        //?} else {
        /*for (int i = 0; i < maxTicks; i++) {
            if (server.computeOnServer(condition::test)) {
                return;
            }
            context.waitTick();
        }
        throw new AssertionError("Timed out waiting for server condition after " + maxTicks + " ticks");
        *///?}
    }

    /**
     * Executes a player-scoped command (such as /pvl confirm, /pvl on, /pvl undo path)
     * as the connected test player rather than as the server console.
     */
    public static void runPlayerCommand(TestServerContext server, String command) {
        server.runCommand("execute as @a run " + command);
    }

    public static void resetConfigDefaults(ClientGameTestContext context) {
        context.runOnClient(client -> {
            PaveletConfig defaults = new PaveletConfig();
            PaveletConfig.setInstance(defaults);
            PaveletConfig.save();
        });
    }

    /**
     * Prepares a clean flat grass arena on the server thread with solid dirt underneath
     * and air above, clearing any lingering dropped item entities.
     */
    public static void prepareGrassArena(
            TestServerContext server,
            int minX, int maxX,
            int minZ, int maxZ,
            int groundY
    ) {
        server.runOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, groundY - 1, z);
                    level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                    pos.set(x, groundY, z);
                    level.setBlock(pos, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (int y = groundY + 1; y <= groundY + 4; y++) {
                        pos.set(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
            AABB box = new AABB(minX - 2, groundY - 1, minZ - 2, maxX + 2, groundY + 8, maxZ + 2);
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
                item.discard();
            }
        });
    }

    public static int countBlocks(
            TestServerContext server,
            int minX, int maxX,
            int minZ, int maxZ,
            int y,
            Predicate<BlockState> predicate
    ) {
        return server.computeOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            int count = 0;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    if (predicate.test(level.getBlockState(pos))) {
                        count++;
                    }
                }
            }
            return count;
        });
    }

    public static int countDroppedItems(
            TestServerContext server,
            int minX, int maxX,
            int minZ, int maxZ,
            int groundY
    ) {
        return server.computeOnServer(mcServer -> {
            ServerLevel level = mcServer.overworld();
            AABB box = new AABB(minX - 2, groundY - 1, minZ - 2, maxX + 2, groundY + 8, maxZ + 2);
            return level.getEntitiesOfClass(ItemEntity.class, box).size();
        });
    }

    /**
     * Aims the client player directly at the top surface center of a ground block so raycasts
     * never clip an adjacent foreground block when standing on the same Y level.
     */
    public static void lookAtBlockTop(ClientGameTestContext context, BlockPos targetPos) {
        context.runOnClient(client -> {
            assertTrue(client.player != null, "Client player must be present to lookAtBlockTop");
            client.player.lookAt(
                    EntityAnchorArgument.Anchor.EYES,
                    new Vec3(targetPos.getX() + 0.5, targetPos.getY() + 0.98, targetPos.getZ() + 0.5)
            );
        });
        context.waitTicks(2);
    }

    public static void teleportPlayerAndAim(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            double x, double y, double z,
            BlockPos lookTarget
    ) {
        server.runOnServer(mcServer -> {
            ServerPlayer player = connection.getServerPlayer();
            player.teleportTo(x, y, z);
            player.setDeltaMovement(0, 0, 0);
        });
        syncPackets(connection);
        context.waitTicks(2);
        if (lookTarget != null) {
            lookAtBlockTop(context, lookTarget);
        }
    }

    public static void captureScreenshot(ClientGameTestContext context, String name) {
        context.waitTicks(2);
        context.takeScreenshot(name);
    }

    /**
     * Counts lines and quads submitted into LevelRenderer's finalized gizmo buffers on the most recently rendered frame.
     */
    public static int countFinalizedGizmoPrimitives(ClientGameTestContext context) {
        int[] counts = countFinalizedGizmoLinesAndQuads(context);
        return counts[0] + counts[1];
    }

    /**
     * Returns [lineCount, quadCount] from LevelRenderer's finalized gizmo buffers on the most recently rendered frame.
     */
    public static int[] countFinalizedGizmoLinesAndQuads(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            try {
                Field finalizedField = LevelRenderer.class.getDeclaredField("finalizedGizmos");
                finalizedField.setAccessible(true);
                Object finalized = finalizedField.get(client.levelRenderer);
                if (finalized == null) {
                    return new int[]{0, 0};
                }
                int linesTotal = 0;
                int quadsTotal = 0;
                for (String accessor : new String[]{"standardPrimitives", "alwaysOnTopPrimitives"}) {
                    Method m = finalized.getClass().getDeclaredMethod(accessor);
                    m.setAccessible(true);
                    Object primitives = m.invoke(finalized);
                    if (primitives == null) {
                        continue;
                    }
                    for (String groupFieldName : new String[]{"opaque", "translucent"}) {
                        Field groupField = primitives.getClass().getDeclaredField(groupFieldName);
                        groupField.setAccessible(true);
                        Object group = groupField.get(primitives);
                        if (group == null) {
                            continue;
                        }
                        Method linesMethod = group.getClass().getDeclaredMethod("lines");
                        linesMethod.setAccessible(true);
                        Method quadsMethod = group.getClass().getDeclaredMethod("quads");
                        quadsMethod.setAccessible(true);
                        List<?> lines = (List<?>) linesMethod.invoke(group);
                        List<?> quads = (List<?>) quadsMethod.invoke(group);
                        linesTotal += lines.size();
                        quadsTotal += quads.size();
                    }
                }
                return new int[]{linesTotal, quadsTotal};
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("Failed to inspect LevelRenderer.finalizedGizmos", e);
            }
        });
    }

    private static ChatComponent getClientChat(Minecraft client) {
        //? if >=26.2 {
        return client.gui.hud.getChat();
        //?} else {
        /*return client.gui.getChat();
        *///?}
    }

    /**
     * Reads all chat messages currently stored in the client ChatComponent (newest first).
     */
    public static List<Component> getClientChatMessages(ClientGameTestContext context) {
        return context.computeOnClient(client -> {
            try {
                ChatComponent chat = getClientChat(client);
                Field allField = ChatComponent.class.getDeclaredField("allMessages");
                allField.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<GuiMessage> messages = (List<GuiMessage>) allField.get(chat);
                List<Component> result = new ArrayList<>();
                if (messages != null) {
                    for (GuiMessage gm : messages) {
                        if (gm != null && gm.content() != null) {
                            result.add(gm.content());
                        }
                    }
                }
                return result;
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException("Failed to inspect ChatComponent.allMessages", e);
            }
        });
    }

    public static void clearClientChat(ClientGameTestContext context) {
        context.runOnClient(client -> getClientChat(client).clearMessages(false));
        context.waitTick();
    }

    /**
     * Searches recent client chat messages for a clickable RUN_COMMAND component whose text contains the needle.
     */
    public static String findChatClickCommand(ClientGameTestContext context, String labelSubstring) {
        String needle = stripFormatting(labelSubstring);
        for (Component msg : getClientChatMessages(context)) {
            String found = findClickCommandRecursive(msg, needle);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static String findClickCommandRecursive(Component component, String needle) {
        if (component == null) {
            return null;
        }
        ClickEvent event = component.getStyle().getClickEvent();
        if (event instanceof ClickEvent.RunCommand runCmd) {
            String text = stripFormatting(component.getString());
            if (text.contains(needle)) {
                return runCmd.command();
            }
        }
        for (Component sibling : component.getSiblings()) {
            String found = findClickCommandRecursive(sibling, needle);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    public static boolean chatContainsText(ClientGameTestContext context, String substring) {
        String needle = stripFormatting(substring).toLowerCase(Locale.ROOT);
        for (Component msg : getClientChatMessages(context)) {
            if (stripFormatting(msg.getString()).toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sends a command directly from the client connection using the player's actual permission level.
     */
    public static void sendClientCommand(ClientGameTestContext context, String commandWithoutSlash) {
        String clean = commandWithoutSlash.startsWith("/") ? commandWithoutSlash.substring(1) : commandWithoutSlash;
        context.runOnClient(client -> {
            assertTrue(client.getConnection() != null, "Client connection must be active to send command");
            client.getConnection().sendCommand(clean);
        });
        context.waitTicks(3);
    }

    /**
     * Synchronizes the player's selected hotbar slot on both client and server.
     */
    public static void selectHotbarSlot(
            ClientGameTestContext context,
            TestServerContext server,
            TestConnectionHandle connection,
            int slot
    ) {
        server.runOnServer(mcServer -> connection.getServerPlayer().getInventory().setSelectedSlot(slot));
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
        syncPackets(connection);
    }
}
