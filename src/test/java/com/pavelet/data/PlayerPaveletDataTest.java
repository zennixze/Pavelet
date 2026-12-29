package com.pavelet.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.pavelet.config.PaveletConfig;
import com.pavelet.data.attachment.PlayerPaveletData;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayerPaveletDataTest {

    @BeforeEach
    void resetConfig() {
        PaveletConfig.getInstance().defaultTool = "minecraft:wooden_shovel";
    }

    @Test
    @DisplayName("PlayerPaveletData default instance has expected default values")
    void testDefaultValues() {
        PlayerPaveletData data = PlayerPaveletData.DEFAULT;

        assertThat(data.enabled()).isFalse();
        assertThat(data.activePreset()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));
        assertThat(data.radiusOverride()).isEqualTo(3);
        assertThat(data.boundTool()).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel"));
    }

    @Test
    @DisplayName("with... methods return modified immutable copies")
    void testImmutableWithMethods() {
        PlayerPaveletData original = PlayerPaveletData.DEFAULT;

        PlayerPaveletData enabledData = original.withEnabled(true);
        assertThat(enabledData.enabled()).isTrue();
        assertThat(original.enabled()).isFalse();

        Identifier stonePreset = Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road");
        PlayerPaveletData presetData = original.withPreset(stonePreset);
        assertThat(presetData.activePreset()).isEqualTo(stonePreset);
        assertThat(original.activePreset()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));

        PlayerPaveletData radiusData = original.withRadius(5);
        assertThat(radiusData.radiusOverride()).isEqualTo(5);

        Identifier ironShovel = Identifier.fromNamespaceAndPath("minecraft", "iron_shovel");
        PlayerPaveletData toolData = original.withBoundTool(ironShovel);
        assertThat(toolData.boundTool()).isEqualTo(ironShovel);
    }

    @ParameterizedTest
    @CsvSource({
            "0, 1",
            "-5, 1",
            "1, 1",
            "3, 3",
            "5, 5",
            "6, 5",
            "100, 5"
    })
    @DisplayName("Radius is always clamped within [1, 5]")
    void testRadiusClamping(int inputRadius, int expectedRadius) {
        PlayerPaveletData data = PlayerPaveletData.DEFAULT.withRadius(inputRadius);
        assertThat(data.radiusOverride()).isEqualTo(expectedRadius);

        PlayerPaveletData custom = new PlayerPaveletData(
                true,
                Identifier.fromNamespaceAndPath("pavelet", "gravel_trail"),
                inputRadius,
                Identifier.fromNamespaceAndPath("minecraft", "diamond_shovel")
        );
        assertThat(custom.radiusOverride()).isEqualTo(expectedRadius);
    }

    @Test
    @DisplayName("PlayerPaveletData roundtrips through Codec serialization")
    void testCodecRoundtrip() {
        PlayerPaveletData original = new PlayerPaveletData(
                true,
                Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"),
                4,
                Identifier.fromNamespaceAndPath("minecraft", "diamond_shovel")
        );

        JsonElement json = PlayerPaveletData.CODEC.encodeStart(JsonOps.INSTANCE, original)
                .getOrThrow(msg -> new AssertionError("Encoding failed: " + msg));

        PlayerPaveletData decoded = PlayerPaveletData.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(msg -> new AssertionError("Decoding failed: " + msg));

        assertThat(decoded).isEqualTo(original);
    }

    @Test
    @DisplayName("PlayerPaveletData Codec handles missing optional fields with defaults")
    void testCodecOptionalFields() {
        JsonObject emptyObj = new JsonObject();

        PlayerPaveletData decoded = PlayerPaveletData.CODEC.parse(JsonOps.INSTANCE, emptyObj)
                .getOrThrow(msg -> new AssertionError("Decoding failed: " + msg));

        assertThat(decoded.enabled()).isFalse();
        assertThat(decoded.activePreset()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));
        assertThat(decoded.radiusOverride()).isEqualTo(3);
        assertThat(decoded.boundTool()).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel"));
    }

    @Test
    @DisplayName("PlayerPaveletData constructor validates null parameters")
    void testNullValidation() {
        assertThatThrownBy(() -> new PlayerPaveletData(false, null, 3, Identifier.fromNamespaceAndPath("minecraft", "stick")))
                .isInstanceOf(NullPointerException.class);

        assertThatThrownBy(() -> new PlayerPaveletData(false, Identifier.fromNamespaceAndPath("pavelet", "test"), 3, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("PlayerPaveletData getDefaultBoundTool returns valid tool or fallback")
    void testGetDefaultBoundTool() {
        Identifier defaultTool = PlayerPaveletData.getDefaultBoundTool();
        assertThat(defaultTool).isNotNull();
        assertThat(defaultTool.toString()).isEqualTo("minecraft:wooden_shovel");
    }
}
