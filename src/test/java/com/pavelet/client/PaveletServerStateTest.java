package com.pavelet.client;

import com.pavelet.client.network.PaveletServerState;
import com.pavelet.config.PaveletConfig;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class PaveletServerStateTest {

    @Test
    @DisplayName("PaveletServerState defaults to FULL_SERVER and supports mode transitions")
    void testStateTransitions() {
        PaveletServerState.setMode(PaveletServerState.Mode.BLUEPRINT_MODE);
        assertThat(PaveletServerState.getCurrentMode()).isEqualTo(PaveletServerState.Mode.BLUEPRINT_MODE);
        assertThat(PaveletServerState.isBlueprintMode()).isTrue();
        assertThat(PaveletServerState.isServerAuthoritative()).isFalse();

        PaveletServerState.setMode(PaveletServerState.Mode.FULL_SERVER);
        assertThat(PaveletServerState.getCurrentMode()).isEqualTo(PaveletServerState.Mode.FULL_SERVER);
        assertThat(PaveletServerState.isBlueprintMode()).isFalse();
        assertThat(PaveletServerState.isServerAuthoritative()).isTrue();
    }

    @Test
    @DisplayName("PaveletServerState handles stencil locking state")
    void testStencilLocking() {
        PaveletServerState.setStencilLocked(false);
        assertThat(PaveletServerState.isStencilLocked()).isFalse();

        PaveletServerState.setStencilLocked(true);
        assertThat(PaveletServerState.isStencilLocked()).isTrue();
    }

    @Test
    @DisplayName("Personal preset permissions honor server toggle, Blueprint Mode, Visual Blueprint Mode, and channel support")
    void testPersonalPresetAvailabilityPredicates() {
        PaveletConfig allowedCfg = new PaveletConfig();
        allowedCfg.allowCustomPlayerPresets = true;
        SyncServerConfigPayload allowedPayload = SyncServerConfigPayload.fromConfig(allowedCfg);

        PaveletConfig deniedCfg = new PaveletConfig();
        deniedCfg.allowCustomPlayerPresets = false;
        SyncServerConfigPayload deniedPayload = SyncServerConfigPayload.fromConfig(deniedCfg);

        // Singleplayer / local always allowed
        assertThat(PaveletServerState.canUsePersonalPresets(false, false, false, deniedPayload, false)).isTrue();
        // Vanilla Blueprint Mode always allowed
        assertThat(PaveletServerState.canUsePersonalPresets(true, true, true, null, false)).isTrue();
        // Visual Blueprint Mode on a Pavelet server (allowSurvivalAutoBuild=false in Survival) always allowed even if server sets allowCustomPlayerPresets=false
        assertThat(PaveletServerState.canUsePersonalPresets(true, false, true, deniedPayload, true)).isTrue();
        // Remote server with auto-build enabled: requires server permission + channel support
        assertThat(PaveletServerState.canUsePersonalPresets(true, false, false, allowedPayload, true)).isTrue();
        assertThat(PaveletServerState.canUsePersonalPresets(true, false, false, allowedPayload, false)).isFalse();
        assertThat(PaveletServerState.canUsePersonalPresets(true, false, false, deniedPayload, true)).isFalse();

        // Strict terrain palette-match guard applies ONLY to personal presets on remote authoritative auto-build servers
        assertThat(PaveletServerState.shouldAllowPaletteBlockMatch(true, true, false, true)).isFalse();
        assertThat(PaveletServerState.shouldAllowPaletteBlockMatch(true, true, false, false)).isTrue();
        assertThat(PaveletServerState.shouldAllowPaletteBlockMatch(true, true, true, true)).isTrue();
        assertThat(PaveletServerState.shouldAllowPaletteBlockMatch(false, true, false, true)).isTrue();
    }
}
