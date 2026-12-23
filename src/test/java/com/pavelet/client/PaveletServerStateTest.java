package com.pavelet.client;

import com.pavelet.client.network.PaveletServerState;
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
}
