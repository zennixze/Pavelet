package com.pavelet.client;

import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.data.attachment.PlayerPaveletData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientInteractionHandlerTest {

    @BeforeEach
    void setUp() {
        ClientWaypointSession.getInstance().clear();
    }

    @Test
    @DisplayName("isValidNextWaypoint correctly enforces minimum 1.5 block distance")
    void testValidNextWaypointDistance() {
        ClientWaypointSession session = ClientWaypointSession.getInstance();
        BlockPos p1 = new BlockPos(0, 64, 0);
        session.addWaypoint(p1);

        // Position less than 1.5 blocks away (dx=1, dy=0, dz=0 => dist=1.0 < 1.5)
        BlockPos tooClose = new BlockPos(1, 64, 0);
        assertThat(ClientInteractionHandler.isValidNextWaypoint(session, tooClose)).isFalse();

        // Position >= 1.5 blocks away (dx=2, dy=0, dz=0 => dist=2.0 >= 1.5)
        BlockPos validPos = new BlockPos(2, 64, 0);
        assertThat(ClientInteractionHandler.isValidNextWaypoint(session, validPos)).isTrue();
    }

    @Test
    @DisplayName("isValidNextWaypoint enforces maxSegmentLength and maxTotalPathLength")
    void testValidNextWaypointEnforcesLengthLimits() {
        com.pavelet.config.PaveletConfig config = com.pavelet.config.PaveletConfig.getInstance();
        int origSeg = config.maxSegmentLength;
        int origTotal = config.maxTotalPathLength;
        try {
            config.maxSegmentLength = 12;
            config.maxTotalPathLength = 20;

            ClientWaypointSession session = ClientWaypointSession.getInstance();
            session.addWaypoint(new BlockPos(0, 64, 0));

            assertThat(ClientInteractionHandler.isValidNextWaypoint(session, new BlockPos(15, 64, 0))).isFalse();
            assertThat(ClientInteractionHandler.isValidNextWaypoint(session, new BlockPos(12, 64, 0))).isTrue();

            session.addWaypoint(new BlockPos(12, 64, 0));
            // 12 + 10 = 22 > 20 total -> rejected
            assertThat(ClientInteractionHandler.isValidNextWaypoint(session, new BlockPos(22, 64, 0))).isFalse();
            // 12 + 8 = 20 <= 20 total -> accepted
            assertThat(ClientInteractionHandler.isValidNextWaypoint(session, new BlockPos(20, 64, 0))).isTrue();
        } finally {
            config.maxSegmentLength = origSeg;
            config.maxTotalPathLength = origTotal;
        }
    }

    @Test
    @DisplayName("isPaveletActive returns false when data is disabled")
    void testIsPaveletActiveWhenDisabled() {
        PlayerPaveletData disabledData = new PlayerPaveletData(
                false,
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                3,
                Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel")
        );

        assertThat(ClientInteractionHandler.isPaveletActive(null, disabledData)).isFalse();
    }

    @Test
    @DisplayName("isBoundTool returns false for null/empty stack")
    void testIsBoundToolNull() {
        PlayerPaveletData data = PlayerPaveletData.DEFAULT;
        assertThat(ClientInteractionHandler.isBoundTool(null, data)).isFalse();
    }

    @Test
    @DisplayName("canUseClientInteraction blocks Spectator always and Adventure only in FULL_SERVER")
    void testCanUseClientInteractionGamemodes() {
        // Spectator is always blocked
        assertThat(ClientInteractionHandler.canUseClientInteraction(true, false, true)).isFalse();
        assertThat(ClientInteractionHandler.canUseClientInteraction(true, false, false)).isFalse();

        // Adventure (!mayBuild) is blocked in FULL_SERVER but allowed in BLUEPRINT_MODE
        assertThat(ClientInteractionHandler.canUseClientInteraction(false, false, true)).isFalse();
        assertThat(ClientInteractionHandler.canUseClientInteraction(false, false, false)).isTrue();

        // Survival / Creative (mayBuild) is allowed in both modes
        assertThat(ClientInteractionHandler.canUseClientInteraction(false, true, true)).isTrue();
        assertThat(ClientInteractionHandler.canUseClientInteraction(false, true, false)).isTrue();

        // Null player is rejected
        assertThat(ClientInteractionHandler.canUseClientInteraction(null)).isFalse();
    }

    @Test
    @DisplayName("toggleModeLocal toggles enabled state locally without requiring server networking")
    void testToggleModeLocal() {
        ClientInteractionHandler.resetClientData();
        boolean initial = ClientInteractionHandler.getPlayerData(null).enabled();

        assertThat(ClientInteractionHandler.toggleModeLocal(null)).isTrue();
        assertThat(ClientInteractionHandler.getPlayerData(null).enabled()).isEqualTo(!initial);

        assertThat(ClientInteractionHandler.toggleModeLocal(null)).isTrue();
        assertThat(ClientInteractionHandler.getPlayerData(null).enabled()).isEqualTo(initial);
    }

    @Test
    @DisplayName("resetClientData restores clientPlayerData to default state")
    void testResetClientData() {
        PlayerPaveletData custom = new PlayerPaveletData(
                true,
                Identifier.fromNamespaceAndPath("pavelet", "stone_road"),
                5,
                Identifier.fromNamespaceAndPath("minecraft", "iron_shovel")
        );
        ClientInteractionHandler.setPlayerData(null, custom);
        assertThat(ClientInteractionHandler.getPlayerData(null)).isEqualTo(custom);

        ClientInteractionHandler.resetClientData();
        PlayerPaveletData reset = ClientInteractionHandler.getPlayerData(null);
        assertThat(reset.activePreset()).isEqualTo(PlayerPaveletData.DEFAULT_PRESET);
        assertThat(reset.radiusOverride()).isEqualTo(com.pavelet.config.PaveletConfig.getInstance().defaultRadius);
        assertThat(reset.boundTool()).isEqualTo(PlayerPaveletData.DEFAULT_BOUND_TOOL);
    }

    @Test
    @DisplayName("toggleBlueprintStencilLock requires >=2 waypoints to lock and unlocks cleanly on second call")
    void testToggleBlueprintStencilLock() {
        com.pavelet.client.network.PaveletServerState.setStencilLocked(false);
        assertThat(ClientInteractionHandler.toggleBlueprintStencilLock(1)).isFalse();
        assertThat(com.pavelet.client.network.PaveletServerState.isStencilLocked()).isFalse();

        assertThat(ClientInteractionHandler.toggleBlueprintStencilLock(2)).isTrue();
        assertThat(com.pavelet.client.network.PaveletServerState.isStencilLocked()).isTrue();

        assertThat(ClientInteractionHandler.toggleBlueprintStencilLock(2)).isTrue();
        assertThat(com.pavelet.client.network.PaveletServerState.isStencilLocked()).isFalse();
    }

    @Test
    @DisplayName("validateNextWaypointEffective enforces synced remote server limits over local config")
    void testValidateNextWaypointEffectiveUsesSyncedServerConfig() {
        try {
            com.pavelet.client.network.PaveletServerState.setMode(com.pavelet.client.network.PaveletServerState.Mode.FULL_SERVER);
            com.pavelet.config.PaveletConfig serverCfg = new com.pavelet.config.PaveletConfig();
            serverCfg.maxSegmentLength = 10;
            serverCfg.maxTotalPathLength = 15;
            com.pavelet.client.network.PaveletServerState.setSyncedServerConfig(
                    com.pavelet.network.s2c.SyncServerConfigPayload.fromConfig(serverCfg)
            );

            var statusTooLongSeg = ClientInteractionHandler.validateNextWaypointEffective(
                    java.util.List.of(new BlockPos(0, 64, 0)),
                    new BlockPos(12, 64, 0)
            );
            assertThat(statusTooLongSeg).isEqualTo(com.pavelet.server.session.ServerWaypointSession.AddWaypointStatus.SEGMENT_TOO_LONG);

            var statusTotalExceeded = ClientInteractionHandler.validateNextWaypointEffective(
                    java.util.List.of(new BlockPos(0, 64, 0), new BlockPos(9, 64, 0)),
                    new BlockPos(18, 64, 0)
            );
            assertThat(statusTotalExceeded).isEqualTo(com.pavelet.server.session.ServerWaypointSession.AddWaypointStatus.TOTAL_LENGTH_EXCEEDED);
        } finally {
            com.pavelet.client.network.PaveletServerState.clearSyncedServerConfig();
        }
    }

    @Test
    @DisplayName("consumeOrArmBuildConfirm enforces 2-step Shift+RMB within 3s and resets on expiry or route edits")
    void testTwoStepBuildConfirmationStateMachine() {
        ClientInteractionHandler.resetPendingBuildConfirm();
        Identifier preset = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        int fp1 = ClientInteractionHandler.computeBuildConfirmFingerprint(
                java.util.List.of(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0)), preset, 3);
        int fp2 = ClientInteractionHandler.computeBuildConfirmFingerprint(
                java.util.List.of(new BlockPos(0, 64, 0), new BlockPos(10, 64, 0)), preset, 4);

        // When confirmBeforeBuild is OFF, first press succeeds immediately
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(false, fp1, 1_000L)).isTrue();

        // When ON: 1st press arms, 2nd press within 3s confirms and disarms, 3rd press starts fresh
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 2_000L)).isFalse();
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 3_500L)).isTrue();
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 3_800L)).isFalse();

        // Expiry (> 3000ms) re-arms instead of confirming
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 7_000L)).isFalse();

        // Changing radius/route fingerprint invalidates armed state and re-arms for new route
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp2, 7_500L)).isFalse();
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp2, 8_200L)).isTrue();

        // Manual reset disarms pending confirmation
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 10_000L)).isFalse();
        ClientInteractionHandler.resetPendingBuildConfirm();
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, fp1, 10_500L)).isFalse();

        // Active build already running bypasses client 2-step so server 5s override prompt does not require 4 clicks
        ClientInteractionHandler.resetPendingBuildConfirm();
        assertThat(ClientInteractionHandler.consumeOrArmBuildConfirm(true, true, fp1, 12_000L)).isTrue();
    }
}
