package com.pavelet.network.c2s;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client-to-server payload to toggle Pavelet active state ON/OFF.
 */
public record ToggleModePayload() implements CustomPacketPayload {

    public static final Type<ToggleModePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "toggle_mode"));

    public static final StreamCodec<ByteBuf, ToggleModePayload> STREAM_CODEC =
            StreamCodec.unit(new ToggleModePayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
