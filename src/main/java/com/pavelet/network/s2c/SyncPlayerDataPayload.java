package com.pavelet.network.s2c;

import com.pavelet.data.attachment.PlayerPaveletData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-to-client packet syncing the player's active Pavelet configuration state.
 */
public record SyncPlayerDataPayload(
        boolean enabled,
        Identifier activePreset,
        int radiusOverride,
        Identifier boundTool
) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SyncPlayerDataPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_player_data"));

    public static final StreamCodec<ByteBuf, SyncPlayerDataPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SyncPlayerDataPayload::enabled,
            Identifier.STREAM_CODEC, SyncPlayerDataPayload::activePreset,
            ByteBufCodecs.VAR_INT, SyncPlayerDataPayload::radiusOverride,
            Identifier.STREAM_CODEC, SyncPlayerDataPayload::boundTool,
            SyncPlayerDataPayload::new
    );

    public static SyncPlayerDataPayload fromData(PlayerPaveletData data) {
        if (data == null) {
            data = PlayerPaveletData.DEFAULT;
        }
        return new SyncPlayerDataPayload(
                data.enabled(),
                data.activePreset(),
                data.radiusOverride(),
                data.boundTool()
        );
    }

    public PlayerPaveletData toData() {
        return new PlayerPaveletData(
                enabled,
                activePreset,
                radiusOverride,
                boundTool
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
