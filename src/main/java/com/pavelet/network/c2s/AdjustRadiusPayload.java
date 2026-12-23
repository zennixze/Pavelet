package com.pavelet.network.c2s;

import com.pavelet.data.preset.PathPreset;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client-to-server payload to adjust the path radius.
 * Clamps radius within [1, 5].
 *
 * @param radius Path radius, clamped between 1 and 5.
 */
public record AdjustRadiusPayload(int radius) implements CustomPacketPayload {

    public static final Type<AdjustRadiusPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "adjust_radius"));

    public static final StreamCodec<ByteBuf, AdjustRadiusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            AdjustRadiusPayload::radius,
            AdjustRadiusPayload::new
    );

    public AdjustRadiusPayload {
        radius = Math.clamp(radius, PathPreset.MIN_RADIUS, PathPreset.MAX_RADIUS);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
