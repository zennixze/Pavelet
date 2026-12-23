package com.pavelet.network.c2s;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Client-to-server payload to select an active path preset.
 *
 * @param presetId Identifier of the selected path preset.
 */
public record SelectPresetPayload(Identifier presetId) implements CustomPacketPayload {

    public static final Type<SelectPresetPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "select_preset"));

    public static final StreamCodec<ByteBuf, SelectPresetPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC,
            SelectPresetPayload::presetId,
            SelectPresetPayload::new
    );

    public SelectPresetPayload {
        Objects.requireNonNull(presetId, "presetId must not be null");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
