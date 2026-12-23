package com.pavelet.network.s2c;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-to-client payload for broadcasting live path building progress to the active builder.
 */
public record BuildProgressPayload(
        int placedCount,
        int totalCount,
        boolean complete,
        boolean cancelled
) implements CustomPacketPayload {

    public static final Type<BuildProgressPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "build_progress"));

    public static final StreamCodec<ByteBuf, BuildProgressPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BuildProgressPayload::placedCount,
            ByteBufCodecs.VAR_INT, BuildProgressPayload::totalCount,
            ByteBufCodecs.BOOL, BuildProgressPayload::complete,
            ByteBufCodecs.BOOL, BuildProgressPayload::cancelled,
            BuildProgressPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
