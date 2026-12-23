package com.pavelet.network.s2c;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Server-to-client payload for syncing nearby builders' active plotting or in-progress building
 * waypoint routes for co-op rendering.
 */
public record SyncCoopWaypointsPayload(
        UUID builderId,
        String builderName,
        List<BlockPos> waypoints,
        int radius,
        Identifier presetId,
        boolean clear,
        boolean building
) implements CustomPacketPayload {

    public static final Type<SyncCoopWaypointsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_coop_waypoints"));

    public static final StreamCodec<ByteBuf, SyncCoopWaypointsPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                UUIDUtil.STREAM_CODEC.encode(buf, payload.builderId());
                ByteBufCodecs.STRING_UTF8.encode(buf, payload.builderName());
                SyncWaypointsPayload.BLOCK_POS_STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, payload.waypoints());
                ByteBufCodecs.VAR_INT.encode(buf, payload.radius());
                Identifier.STREAM_CODEC.encode(buf, payload.presetId());
                ByteBufCodecs.BOOL.encode(buf, payload.clear());
                ByteBufCodecs.BOOL.encode(buf, payload.building());
            },
            buf -> new SyncCoopWaypointsPayload(
                    UUIDUtil.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    SyncWaypointsPayload.BLOCK_POS_STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf)
            )
    );

    /**
     * Backwards-compatible 6-argument constructor defaulting {@code building} to {@code false} (plotting mode).
     */
    public SyncCoopWaypointsPayload(
            UUID builderId,
            String builderName,
            List<BlockPos> waypoints,
            int radius,
            Identifier presetId,
            boolean clear
    ) {
        this(builderId, builderName, waypoints, radius, presetId, clear, false);
    }

    public SyncCoopWaypointsPayload {
        Objects.requireNonNull(builderId, "builderId must not be null");
        builderName = (builderName != null && !builderName.isBlank()) ? builderName : "Builder";
        waypoints = (waypoints != null) ? List.copyOf(waypoints) : List.of();
        presetId = (presetId != null) ? presetId : Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
