package com.pavelet.network.c2s;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Client-to-server payload to update the player's active bound tool item ID.
 *
 * @param toolId Identifier of the bound tool.
 */
public record BindToolPayload(Identifier toolId) implements CustomPacketPayload {

    public static final Type<BindToolPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "bind_tool"));

    public static final StreamCodec<ByteBuf, BindToolPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC,
            BindToolPayload::toolId,
            BindToolPayload::new
    );

    public BindToolPayload {
        Objects.requireNonNull(toolId, "toolId must not be null");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
