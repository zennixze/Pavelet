package com.pavelet.network;

import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.network.c2s.SyncCustomPresetPayload;
import com.pavelet.network.s2c.BuildProgressPayload;
import com.pavelet.network.s2c.SyncActiveBuildPayload;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PaveletNewPayloadsTest {

    @Test
    @DisplayName("BuildProgressPayload should serialize and deserialize accurately")
    void testBuildProgressPayloadCodec() {
        BuildProgressPayload original = new BuildProgressPayload(45, 100, false, false);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        BuildProgressPayload.STREAM_CODEC.encode(buf, original);
        BuildProgressPayload decoded = BuildProgressPayload.STREAM_CODEC.decode(buf);

        assertEquals(45, decoded.placedCount());
        assertEquals(100, decoded.totalCount());
        assertFalse(decoded.complete());
        assertFalse(decoded.cancelled());
        assertEquals(BuildProgressPayload.TYPE, decoded.type());
    }

    @Test
    @DisplayName("SyncCoopWaypointsPayload should serialize and deserialize accurately")
    void testSyncCoopWaypointsPayloadCodec() {
        UUID builderId = UUID.randomUUID();
        List<BlockPos> waypoints = List.of(new BlockPos(10, 64, 20), new BlockPos(15, 64, 30));
        Identifier presetId = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");

        SyncCoopWaypointsPayload original = new SyncCoopWaypointsPayload(
                builderId, "Steve", waypoints, 3, presetId, false, false
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        SyncCoopWaypointsPayload.STREAM_CODEC.encode(buf, original);
        SyncCoopWaypointsPayload decoded = SyncCoopWaypointsPayload.STREAM_CODEC.decode(buf);

        assertEquals(builderId, decoded.builderId());
        assertEquals("Steve", decoded.builderName());
        assertEquals(2, decoded.waypoints().size());
        assertEquals(new BlockPos(10, 64, 20), decoded.waypoints().get(0));
        assertEquals(3, decoded.radius());
        assertEquals(presetId, decoded.presetId());
        assertFalse(decoded.clear());
        assertFalse(decoded.building());

        // Active building state (building = true) roundtrips cleanly
        SyncCoopWaypointsPayload buildingPayload = new SyncCoopWaypointsPayload(
                builderId, "Steve", waypoints, 3, presetId, false, true
        );
        FriendlyByteBuf buildBuf = new FriendlyByteBuf(Unpooled.buffer());
        SyncCoopWaypointsPayload.STREAM_CODEC.encode(buildBuf, buildingPayload);
        SyncCoopWaypointsPayload decodedBuilding = SyncCoopWaypointsPayload.STREAM_CODEC.decode(buildBuf);
        assertTrue(decodedBuilding.building());
        assertFalse(decodedBuilding.clear());
    }

    @Test
    @DisplayName("SyncServerConfigPayload roundtrips all 12 server rules and overlays onto local config")
    void testSyncServerConfigPayloadCodecAndEffectiveConfig() {
        com.pavelet.config.PaveletConfig serverCfg = new com.pavelet.config.PaveletConfig();
        serverCfg.defaultRadius = 4;
        serverCfg.ticksPerBatch = 120;
        serverCfg.maxSegmentLength = 64;
        serverCfg.maxTotalPathLength = 256;
        serverCfg.requireMaterialsInSurvival = false;
        serverCfg.consumeToolDurability = false;
        serverCfg.survivalProximityMode = false;
        serverCfg.survivalReachDistance = 5.5;
        serverCfg.survivalBlocksPerSecond = 6;
        serverCfg.requireCorrectToolType = false;
        serverCfg.protectCoreZone = false;
        serverCfg.allowSurvivalAutoBuild = false;
        serverCfg.allowCustomPlayerPresets = false;

        var original = com.pavelet.network.s2c.SyncServerConfigPayload.fromConfig(serverCfg);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        com.pavelet.network.s2c.SyncServerConfigPayload.STREAM_CODEC.encode(buf, original);
        var decoded = com.pavelet.network.s2c.SyncServerConfigPayload.STREAM_CODEC.decode(buf);

        assertEquals(original, decoded);
        assertEquals(com.pavelet.network.s2c.SyncServerConfigPayload.TYPE, decoded.type());
        assertFalse(decoded.allowCustomPlayerPresets());
        assertFalse(decoded.playerCanUseCustomPresets());

        com.pavelet.config.PaveletConfig localCfg = new com.pavelet.config.PaveletConfig();
        localCfg.showWaypointPreview = false; // Client visual settings must be preserved
        localCfg.ghostBlockStyle = com.pavelet.config.PaveletConfig.GHOST_STYLE_TINTED;
        localCfg.ghostBlockOpacity = 0.75f;
        com.pavelet.config.PaveletConfig effective = decoded.toEffectiveConfig(localCfg);

        assertFalse(effective.showWaypointPreview);
        assertEquals(com.pavelet.config.PaveletConfig.GHOST_STYLE_TINTED, effective.ghostBlockStyle);
        assertEquals(0.75f, effective.ghostBlockOpacity, 1e-6f);
        assertEquals(4, decoded.defaultRadius());
        assertEquals(localCfg.defaultRadius, effective.defaultRadius);
        assertEquals(120, effective.ticksPerBatch);
        assertEquals(64, effective.maxSegmentLength);
        assertEquals(256, effective.maxTotalPathLength);
        assertFalse(effective.requireMaterialsInSurvival);
        assertFalse(effective.consumeToolDurability);
        assertFalse(effective.survivalProximityMode);
        assertEquals(5.5, effective.survivalReachDistance, 1e-6);
        assertEquals(6, effective.survivalBlocksPerSecond);
        assertFalse(effective.requireCorrectToolType);
        assertFalse(effective.protectCoreZone);
        assertFalse(effective.allowSurvivalAutoBuild);
        assertFalse(effective.allowCustomPlayerPresets);
    }

    @Test
    @DisplayName("SyncCustomPresetPayload roundtrips a personal PathPreset accurately")
    void testSyncCustomPresetPayloadCodec() {
        PathPreset preset = new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "my_custom_road"),
                1,
                "My Custom Road",
                "preset.pavelet.my_custom_road",
                98765L,
                4,
                0.18,
                0.45,
                "#pavelet:natural_terrains",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                false,
                List.of(
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "dirt_path"), 65.0, PlacementZone.CORE),
                        new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", "stone_bricks"), 35.0, PlacementZone.EDGE)
                )
        );
        SyncCustomPresetPayload original = new SyncCustomPresetPayload(preset);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());

        SyncCustomPresetPayload.STREAM_CODEC.encode(buf, original);
        SyncCustomPresetPayload decoded = SyncCustomPresetPayload.STREAM_CODEC.decode(buf);

        assertEquals(SyncCustomPresetPayload.TYPE, decoded.type());
        assertEquals(preset, decoded.preset());
    }

    @Test
    @DisplayName("SyncActiveBuildPayload should serialize active route and clear payloads accurately")
    void testSyncActiveBuildPayloadCodec() {
        List<BlockPos> waypoints = List.of(new BlockPos(0, 64, 0), new BlockPos(12, 65, 8), new BlockPos(24, 64, 16));
        Identifier presetId = Identifier.fromNamespaceAndPath("pavelet", "cobblestone_highway");
        SyncActiveBuildPayload original = new SyncActiveBuildPayload(waypoints, 4, presetId, true);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        SyncActiveBuildPayload.STREAM_CODEC.encode(buf, original);
        SyncActiveBuildPayload decoded = SyncActiveBuildPayload.STREAM_CODEC.decode(buf);

        assertEquals(SyncActiveBuildPayload.TYPE, decoded.type());
        assertEquals(waypoints, decoded.waypoints());
        assertEquals(4, decoded.radius());
        assertEquals(presetId, decoded.presetId());
        assertTrue(decoded.active());

        FriendlyByteBuf clearBuf = new FriendlyByteBuf(Unpooled.buffer());
        SyncActiveBuildPayload.STREAM_CODEC.encode(clearBuf, SyncActiveBuildPayload.clear());
        SyncActiveBuildPayload decodedClear = SyncActiveBuildPayload.STREAM_CODEC.decode(clearBuf);

        assertFalse(decodedClear.active());
        assertTrue(decodedClear.waypoints().isEmpty());
    }
}
