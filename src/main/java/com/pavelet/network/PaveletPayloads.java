package com.pavelet.network;

import com.pavelet.network.c2s.AdjustRadiusPayload;
import com.pavelet.network.c2s.BindToolPayload;
import com.pavelet.network.c2s.SelectPresetPayload;
import com.pavelet.network.c2s.SyncCustomPresetPayload;
import com.pavelet.network.c2s.ToggleModePayload;
import com.pavelet.network.c2s.WaypointActionPayload;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import com.pavelet.network.s2c.SyncPlayerDataPayload;
import com.pavelet.network.s2c.SyncPresetsPayload;
import com.pavelet.network.s2c.SyncServerConfigPayload;
import com.pavelet.network.s2c.SyncWaypointsPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Registry and identifier definitions for all Pavelet C2S and S2C network payloads.
 */
public final class PaveletPayloads {

    private PaveletPayloads() {}

    // C2S Payload Types
    public static final CustomPacketPayload.Type<ToggleModePayload> TOGGLE_MODE_TYPE = ToggleModePayload.TYPE;
    public static final CustomPacketPayload.Type<SelectPresetPayload> SELECT_PRESET_TYPE = SelectPresetPayload.TYPE;
    public static final CustomPacketPayload.Type<AdjustRadiusPayload> ADJUST_RADIUS_TYPE = AdjustRadiusPayload.TYPE;
    public static final CustomPacketPayload.Type<BindToolPayload> BIND_TOOL_TYPE = BindToolPayload.TYPE;
    public static final CustomPacketPayload.Type<WaypointActionPayload> WAYPOINT_ACTION_TYPE = WaypointActionPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncCustomPresetPayload> SYNC_CUSTOM_PRESET_TYPE = SyncCustomPresetPayload.TYPE;

    // S2C Payload Types
    public static final CustomPacketPayload.Type<SyncPresetsPayload> SYNC_PRESETS_TYPE = SyncPresetsPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncWaypointsPayload> SYNC_WAYPOINTS_TYPE = SyncWaypointsPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncPlayerDataPayload> SYNC_PLAYER_DATA_TYPE = SyncPlayerDataPayload.TYPE;
    public static final CustomPacketPayload.Type<BuildProgressPayload> BUILD_PROGRESS_TYPE = BuildProgressPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncCoopWaypointsPayload> SYNC_COOP_WAYPOINTS_TYPE = SyncCoopWaypointsPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncServerConfigPayload> SYNC_SERVER_CONFIG_TYPE = SyncServerConfigPayload.TYPE;
    public static final CustomPacketPayload.Type<SyncActiveBuildPayload> SYNC_ACTIVE_BUILD_TYPE = SyncActiveBuildPayload.TYPE;

    /**
     * Registers all client-to-server (C2S) custom play payloads.
     */
    public static void registerC2SPayloads() {
        PayloadTypeRegistry.serverboundPlay().register(ToggleModePayload.TYPE, ToggleModePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SelectPresetPayload.TYPE, SelectPresetPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdjustRadiusPayload.TYPE, AdjustRadiusPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BindToolPayload.TYPE, BindToolPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WaypointActionPayload.TYPE, WaypointActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SyncCustomPresetPayload.TYPE, SyncCustomPresetPayload.STREAM_CODEC);
    }

    /**
     * Registers all server-to-client (S2C) custom play payloads.
     */
    public static void registerS2CPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(SyncPresetsPayload.TYPE, SyncPresetsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncWaypointsPayload.TYPE, SyncWaypointsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncPlayerDataPayload.TYPE, SyncPlayerDataPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BuildProgressPayload.TYPE, BuildProgressPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncCoopWaypointsPayload.TYPE, SyncCoopWaypointsPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncServerConfigPayload.TYPE, SyncServerConfigPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SyncActiveBuildPayload.TYPE, SyncActiveBuildPayload.STREAM_CODEC);
    }

    /**
     * Registers both C2S and S2C payloads.
     */
    public static void registerPayloads() {
        registerC2SPayloads();
        registerS2CPayloads();
    }
}
