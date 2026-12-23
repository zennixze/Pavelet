package com.pavelet.network;

import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.SelectPresetPayload;
import com.pavelet.network.c2s.ToggleModePayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncWaypointsPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaveletPayloadsTest {

    @Test
    @DisplayName("ToggleModePayload roundtrips correctly with unit codec")
    void testToggleModePayloadRoundtrip() {
        ToggleModePayload payload = new ToggleModePayload();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        ToggleModePayload.STREAM_CODEC.encode(buf, payload);
        ToggleModePayload decoded = ToggleModePayload.STREAM_CODEC.decode(buf);

        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(ToggleModePayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "toggle_mode"));
    }

    @Test
    @DisplayName("SelectPresetPayload roundtrips correctly with valid identifier")
    void testSelectPresetPayloadRoundtrip() {
        Identifier id = Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road");
        SelectPresetPayload payload = new SelectPresetPayload(id);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        SelectPresetPayload.STREAM_CODEC.encode(buf, payload);
        SelectPresetPayload decoded = SelectPresetPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.presetId()).isEqualTo(id);
        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(SelectPresetPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "select_preset"));
    }

    @Test
    @DisplayName("SelectPresetPayload rejects null identifier")
    void testSelectPresetPayloadNullValidation() {
        assertThatThrownBy(() -> new SelectPresetPayload(null))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "1, 1",
            "3, 3",
            "5, 5",
            "0, 1",
            "-5, 1",
            "6, 5",
            "100, 5"
    })
    @DisplayName("AdjustRadiusPayload clamps radius correctly to [1, 5] on construction and roundtrips")
    void testAdjustRadiusPayload(int inputRadius, int expectedRadius) {
        AdjustRadiusPayload payload = new AdjustRadiusPayload(inputRadius);
        assertThat(payload.radius()).isEqualTo(expectedRadius);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        AdjustRadiusPayload.STREAM_CODEC.encode(buf, payload);
        AdjustRadiusPayload decoded = AdjustRadiusPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.radius()).isEqualTo(expectedRadius);
        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(AdjustRadiusPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "adjust_radius"));
    }

    @Test
    @DisplayName("WaypointActionPayload roundtrips correctly for all Action enum values")
    void testWaypointActionPayloadRoundtrip() {
        for (WaypointActionPayload.Action action : WaypointActionPayload.Action.values()) {
            BlockPos pos = new BlockPos(123, 64, -456);
            WaypointActionPayload payload = new WaypointActionPayload(action, pos);

            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            WaypointActionPayload.STREAM_CODEC.encode(buf, payload);
            WaypointActionPayload decoded = WaypointActionPayload.STREAM_CODEC.decode(buf);

            assertThat(decoded.action()).isEqualTo(action);
            assertThat(decoded.pos()).isEqualTo(pos);
            assertThat(decoded).isEqualTo(payload);
            assertThat(decoded.type()).isEqualTo(WaypointActionPayload.TYPE);
            assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "waypoint_action"));
        }
    }

    @Test
    @DisplayName("WaypointActionPayload convenience factory methods work as expected")
    void testWaypointActionPayloadFactoryMethods() {
        BlockPos pos = new BlockPos(10, 20, 30);

        WaypointActionPayload add = WaypointActionPayload.add(pos);
        assertThat(add.action()).isEqualTo(WaypointActionPayload.Action.ADD);
        assertThat(add.pos()).isEqualTo(pos);

        WaypointActionPayload confirm = WaypointActionPayload.confirm();
        assertThat(confirm.action()).isEqualTo(WaypointActionPayload.Action.CONFIRM);
        assertThat(confirm.pos()).isEqualTo(BlockPos.ZERO);

        WaypointActionPayload undo = WaypointActionPayload.undo();
        assertThat(undo.action()).isEqualTo(WaypointActionPayload.Action.UNDO);
        assertThat(undo.pos()).isEqualTo(BlockPos.ZERO);

        WaypointActionPayload clear = WaypointActionPayload.clear();
        assertThat(clear.action()).isEqualTo(WaypointActionPayload.Action.CLEAR);
        assertThat(clear.pos()).isEqualTo(BlockPos.ZERO);
    }

    @Test
    @DisplayName("WaypointActionPayload handles null parameters safely")
    void testWaypointActionPayloadNullValidation() {
        assertThatThrownBy(() -> new WaypointActionPayload(null, BlockPos.ZERO))
                .isInstanceOf(NullPointerException.class);

        // Null BlockPos should default to BlockPos.ZERO without throwing
        WaypointActionPayload payload = new WaypointActionPayload(WaypointActionPayload.Action.CONFIRM, null);
        assertThat(payload.pos()).isEqualTo(BlockPos.ZERO);
    }

    @Test
    @DisplayName("SyncPresetsPayload roundtrips list of PathPreset")
    void testSyncPresetsPayloadRoundtrip() {
        PathPreset preset1 = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"),
                1,
                "Rustic Dirt Path",
                "preset.pavelet.rustic_dirt_path",
                42L,
                3,
                0.15,
                0.40,
                "#c:soils",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 60, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "coarse_dirt"), 40, PlacementZone.EDGE)
                )
        );

        SyncPresetsPayload payload = new SyncPresetsPayload(List.of(preset1));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        SyncPresetsPayload.STREAM_CODEC.encode(buf, payload);
        SyncPresetsPayload decoded = SyncPresetsPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.presets()).hasSize(1);
        assertThat(decoded.presets().get(0)).isEqualTo(preset1);
        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(SyncPresetsPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_presets"));
    }

    @Test
    @DisplayName("SyncWaypointsPayload roundtrips list of BlockPos")
    void testSyncWaypointsPayloadRoundtrip() {
        List<BlockPos> waypoints = List.of(
                new BlockPos(1, 2, 3),
                new BlockPos(4, 5, 6),
                new BlockPos(7, 8, 9)
        );
        SyncWaypointsPayload payload = new SyncWaypointsPayload(waypoints);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        SyncWaypointsPayload.STREAM_CODEC.encode(buf, payload);
        SyncWaypointsPayload decoded = SyncWaypointsPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.waypoints()).isEqualTo(waypoints);
        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(SyncWaypointsPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_waypoints"));
    }

    @Test
    @DisplayName("SyncPlayerDataPayload roundtrips properly with PlayerPaveletData")
    void testSyncPlayerDataPayloadRoundtrip() {
        com.pavelet.data.attachment.PlayerPaveletData data = new com.pavelet.data.attachment.PlayerPaveletData(
                true,
                Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"),
                4,
                Identifier.fromNamespaceAndPath("minecraft", "iron_shovel")
        );

        com.pavelet.network.s2c.SyncPlayerDataPayload payload = com.pavelet.network.s2c.SyncPlayerDataPayload.fromData(data);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        com.pavelet.network.s2c.SyncPlayerDataPayload.STREAM_CODEC.encode(buf, payload);
        com.pavelet.network.s2c.SyncPlayerDataPayload decoded = com.pavelet.network.s2c.SyncPlayerDataPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.enabled()).isTrue();
        assertThat(decoded.activePreset()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "stone_cobble_road"));
        assertThat(decoded.radiusOverride()).isEqualTo(4);
        assertThat(decoded.boundTool()).isEqualTo(Identifier.fromNamespaceAndPath("minecraft", "iron_shovel"));
        assertThat(decoded.toData()).isEqualTo(data);
        assertThat(decoded.type()).isEqualTo(com.pavelet.network.s2c.SyncPlayerDataPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_player_data"));
    }

    @Test
    @DisplayName("PaveletPayloads types match expected identifiers and registerPayloads runs safely")
    void testPaveletPayloadsConstantsAndRegistration() {
        assertThat(PaveletPayloads.TOGGLE_MODE_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "toggle_mode"));
        assertThat(PaveletPayloads.SELECT_PRESET_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "select_preset"));
        assertThat(PaveletPayloads.ADJUST_RADIUS_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "adjust_radius"));
        assertThat(PaveletPayloads.BIND_TOOL_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "bind_tool"));
        assertThat(PaveletPayloads.WAYPOINT_ACTION_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "waypoint_action"));
        assertThat(PaveletPayloads.SYNC_PRESETS_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_presets"));
        assertThat(PaveletPayloads.SYNC_WAYPOINTS_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_waypoints"));
        assertThat(PaveletPayloads.SYNC_PLAYER_DATA_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_player_data"));
        assertThat(PaveletPayloads.BUILD_PROGRESS_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "build_progress"));
        assertThat(PaveletPayloads.SYNC_COOP_WAYPOINTS_TYPE.id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "sync_coop_waypoints"));

        // Registration can be executed without exceptions
        PaveletPayloads.registerPayloads();
    }

    @Test
    @DisplayName("BindToolPayload roundtrips correctly with valid identifier")
    void testBindToolPayloadRoundtrip() {
        Identifier id = Identifier.fromNamespaceAndPath("minecraft", "blaze_rod");
        com.pavelet.network.c2s.BindToolPayload payload = new com.pavelet.network.c2s.BindToolPayload(id);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        com.pavelet.network.c2s.BindToolPayload.STREAM_CODEC.encode(buf, payload);
        com.pavelet.network.c2s.BindToolPayload decoded = com.pavelet.network.c2s.BindToolPayload.STREAM_CODEC.decode(buf);

        assertThat(decoded.toolId()).isEqualTo(id);
        assertThat(decoded).isEqualTo(payload);
        assertThat(decoded.type()).isEqualTo(com.pavelet.network.c2s.BindToolPayload.TYPE);
        assertThat(decoded.type().id()).isEqualTo(Identifier.fromNamespaceAndPath("pavelet", "bind_tool"));
    }
}
