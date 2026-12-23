package com.pavelet.network.s2c;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Server-to-client payload syncing an active Survival construction route so the client
 * can keep rendering a 3D hologram guide of remaining unbuilt blocks while the player walks.
 *
 * @param waypoints Spline control points of the confirmed active build.
 * @param radius    Effective path radius used when planning the build.
 * @param presetId  Preset identifier used when planning the build.
 * @param active    True while construction is active; false to clear the active guide.
 */
public record SyncActiveBuildPayload(
        List<BlockPos> waypoints,
        int radius,
        Identifier presetId,
        boolean active
) implements CustomPacketPayload {

    public static final Type<SyncActiveBuildPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_active_build"));

    private static final Identifier DEFAULT_PRESET =
            Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");

    public static final StreamCodec<ByteBuf, SyncActiveBuildPayload> STREAM_CODEC = StreamCodec.composite(
            SyncWaypointsPayload.BLOCK_POS_STREAM_CODEC.apply(ByteBufCodecs.list()), SyncActiveBuildPayload::waypoints,
            ByteBufCodecs.VAR_INT, SyncActiveBuildPayload::radius,
            Identifier.STREAM_CODEC, SyncActiveBuildPayload::presetId,
            ByteBufCodecs.BOOL, SyncActiveBuildPayload::active,
            SyncActiveBuildPayload::new
    );

    public SyncActiveBuildPayload {
        waypoints = (waypoints != null) ? List.copyOf(waypoints) : List.of();
        radius = Math.max(1, radius);
        presetId = (presetId != null) ? presetId : DEFAULT_PRESET;
    }

    /**
     * Creates a clear payload instructing the client to hide its active build 3D guide.
     */
    public static SyncActiveBuildPayload clear() {
        return new SyncActiveBuildPayload(List.of(), 3, DEFAULT_PRESET, false);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
