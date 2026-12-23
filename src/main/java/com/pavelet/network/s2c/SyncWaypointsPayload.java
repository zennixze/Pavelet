package com.pavelet.network.s2c;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Server-to-client payload for syncing active waypoint nodes to the player's client session.
 *
 * @param waypoints List of block positions representing waypoint control nodes.
 */
public record SyncWaypointsPayload(List<BlockPos> waypoints) implements CustomPacketPayload {

    public static final Type<SyncWaypointsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_waypoints"));

    public static final StreamCodec<ByteBuf, BlockPos> BLOCK_POS_STREAM_CODEC = StreamCodec.of(
            (buf, pos) -> {
                ByteBufCodecs.VAR_INT.encode(buf, pos.getX());
                ByteBufCodecs.VAR_INT.encode(buf, pos.getY());
                ByteBufCodecs.VAR_INT.encode(buf, pos.getZ());
            },
            buf -> new BlockPos(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf)
            )
    );

    public static final StreamCodec<ByteBuf, SyncWaypointsPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> BLOCK_POS_STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, payload.waypoints()),
            buf -> new SyncWaypointsPayload(BLOCK_POS_STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf))
    );

    public SyncWaypointsPayload {
        Objects.requireNonNull(waypoints, "waypoints must not be null");
        waypoints = List.copyOf(waypoints);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
