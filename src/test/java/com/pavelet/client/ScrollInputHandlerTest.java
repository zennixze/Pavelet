package com.pavelet.client;

import com.pavelet.client.input.ScrollInputHandler;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ScrollInputHandlerTest {

    private List<Identifier> presets;
    private Identifier preset1;
    private Identifier preset2;
    private Identifier preset3;

    @BeforeEach
    void setUp() {
        preset1 = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        preset2 = Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road");
        preset3 = Identifier.fromNamespaceAndPath("pavelet", "gravel_trail");
        presets = List.of(preset1, preset2, preset3);
    }

    @Test
    @DisplayName("getNextPreset cycles forward cleanly")
    void testGetNextPresetForward() {
        Identifier next = ScrollInputHandler.getNextPreset(preset1, presets, 1);
        assertThat(next).isEqualTo(preset2);

        Identifier next2 = ScrollInputHandler.getNextPreset(preset2, presets, 1);
        assertThat(next2).isEqualTo(preset3);

        Identifier wrapped = ScrollInputHandler.getNextPreset(preset3, presets, 1);
        assertThat(wrapped).isEqualTo(preset1);
    }

    @Test
    @DisplayName("getNextPreset cycles backward cleanly")
    void testGetNextPresetBackward() {
        Identifier prev = ScrollInputHandler.getNextPreset(preset1, presets, -1);
        assertThat(prev).isEqualTo(preset3);

        Identifier prev2 = ScrollInputHandler.getNextPreset(preset3, presets, -1);
        assertThat(prev2).isEqualTo(preset2);
    }

    @Test
    @DisplayName("getNextPreset with empty or unknown preset falls back gracefully")
    void testGetNextPresetEdgeCases() {
        Identifier unknown = Identifier.fromNamespaceAndPath("custom", "unknown");
        Identifier fallback = ScrollInputHandler.getNextPreset(unknown, presets, 1);
        assertThat(fallback).isEqualTo(preset1);

        Identifier fromEmpty = ScrollInputHandler.getNextPreset(unknown, List.of(), 1);
        assertThat(fromEmpty).isEqualTo(unknown);
    }

    @Test
    @DisplayName("getAdjustedRadius clamps within [1, 5]")
    void testGetAdjustedRadiusClamping() {
        assertThat(ScrollInputHandler.getAdjustedRadius(3, 1)).isEqualTo(4);
        assertThat(ScrollInputHandler.getAdjustedRadius(5, 1)).isEqualTo(5);
        assertThat(ScrollInputHandler.getAdjustedRadius(3, -1)).isEqualTo(2);
        assertThat(ScrollInputHandler.getAdjustedRadius(1, -1)).isEqualTo(1);
    }

    @Test
    @DisplayName("handleScroll returns false if screen is open or player not holding path tool")
    void testHandleScrollInactive() {
        AtomicReference<Identifier> sentPreset = new AtomicReference<>();
        AtomicInteger sentRadius = new AtomicInteger(-1);
        ScrollInputHandler.NetworkActionCallback callback = new ScrollInputHandler.NetworkActionCallback() {
            @Override
            public void onSelectPreset(Identifier presetId) {
                sentPreset.set(presetId);
            }

            @Override
            public void onAdjustRadius(int radius) {
                sentRadius.set(radius);
            }
        };

        // Screen open -> false
        boolean result1 = ScrollInputHandler.handleScroll(
                1.0, true, false, true, true, 3, preset1, presets, callback
        );
        assertThat(result1).isFalse();
        assertThat(sentPreset.get()).isNull();

        // Not holding tool -> false
        boolean result2 = ScrollInputHandler.handleScroll(
                1.0, true, false, false, false, 3, preset1, presets, callback
        );
        assertThat(result2).isFalse();
        assertThat(sentPreset.get()).isNull();
    }

    @Test
    @DisplayName("handleScroll with Shift cycles preset and invokes callback")
    void testHandleScrollShiftCyclePreset() {
        AtomicReference<Identifier> sentPreset = new AtomicReference<>();
        ScrollInputHandler.NetworkActionCallback callback = new ScrollInputHandler.NetworkActionCallback() {
            @Override
            public void onSelectPreset(Identifier presetId) {
                sentPreset.set(presetId);
            }

            @Override
            public void onAdjustRadius(int radius) {}
        };

        boolean handled = ScrollInputHandler.handleScroll(
                1.0, true, false, true, false, 3, preset1, presets, callback
        );
        assertThat(handled).isTrue();
        assertThat(sentPreset.get()).isEqualTo(preset2);

        // Reverse scroll
        boolean handledPrev = ScrollInputHandler.handleScroll(
                -1.0, true, false, true, false, 3, preset1, presets, callback
        );
        assertThat(handledPrev).isTrue();
        assertThat(sentPreset.get()).isEqualTo(preset3);
    }

    @Test
    @DisplayName("handleScroll with Radius Modifier adjusts radius and invokes callback")
    void testHandleScrollRadiusModifier() {
        AtomicInteger sentRadius = new AtomicInteger(-1);
        ScrollInputHandler.NetworkActionCallback callback = new ScrollInputHandler.NetworkActionCallback() {
            @Override
            public void onSelectPreset(Identifier presetId) {}

            @Override
            public void onAdjustRadius(int radius) {
                sentRadius.set(radius);
            }
        };

        boolean handled = ScrollInputHandler.handleScroll(
                1.0, false, true, true, false, 3, preset1, presets, callback
        );
        assertThat(handled).isTrue();
        assertThat(sentRadius.get()).isEqualTo(4);

        // Clamping check at upper bound
        boolean handledMax = ScrollInputHandler.handleScroll(
                1.0, false, true, true, false, 5, preset1, presets, callback
        );
        assertThat(handledMax).isTrue();
        assertThat(sentRadius.get()).isEqualTo(5);
    }

    @Test
    @DisplayName("handleScroll without modifier returns false (unconsumed)")
    void testHandleScrollNoModifier() {
        ScrollInputHandler.NetworkActionCallback callback = new ScrollInputHandler.NetworkActionCallback() {
            @Override
            public void onSelectPreset(Identifier presetId) {}

            @Override
            public void onAdjustRadius(int radius) {}
        };

        boolean handled = ScrollInputHandler.handleScroll(
                1.0, false, false, true, false, 3, preset1, presets, callback
        );
        assertThat(handled).isFalse();
    }
}
