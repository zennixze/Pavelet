package com.pavelet.network.s2c;

import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PlacementZone;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Server-to-client payload for syncing loaded path presets to connecting clients.
 *
 * @param presets List of path presets loaded on the server.
 */
public record SyncPresetsPayload(List<PathPreset> presets) implements CustomPacketPayload {

    public static final Type<SyncPresetsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_presets"));

    public static final StreamCodec<ByteBuf, PlacementZone> PLACEMENT_ZONE_STREAM_CODEC = StreamCodec.of(
            (buf, zone) -> ByteBufCodecs.VAR_INT.encode(buf, zone.ordinal()),
            buf -> {
                int ord = ByteBufCodecs.VAR_INT.decode(buf);
                PlacementZone[] values = PlacementZone.values();
                return (ord >= 0 && ord < values.length) ? values[ord] : PlacementZone.ANY;
            }
    );

    public static final StreamCodec<ByteBuf, PaletteEntry> PALETTE_ENTRY_STREAM_CODEC = StreamCodec.of(
            (buf, entry) -> {
                Identifier.STREAM_CODEC.encode(buf, entry.blockId());
                ByteBufCodecs.DOUBLE.encode(buf, entry.weight());
                PLACEMENT_ZONE_STREAM_CODEC.encode(buf, entry.zone());
            },
            buf -> new PaletteEntry(
                    Identifier.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    PLACEMENT_ZONE_STREAM_CODEC.decode(buf)
            )
    );

    public static final StreamCodec<ByteBuf, PathPreset> PATH_PRESET_STREAM_CODEC = StreamCodec.of(
            (buf, preset) -> {
                Identifier.STREAM_CODEC.encode(buf, preset.id());
                ByteBufCodecs.VAR_INT.encode(buf, preset.formatVersion());
                ByteBufCodecs.STRING_UTF8.encode(buf, preset.name());
                ByteBufCodecs.STRING_UTF8.encode(buf, preset.translationKey());
                ByteBufCodecs.VAR_LONG.encode(buf, preset.seed());
                ByteBufCodecs.VAR_INT.encode(buf, preset.defaultRadius());
                ByteBufCodecs.DOUBLE.encode(buf, preset.noiseScale());
                ByteBufCodecs.DOUBLE.encode(buf, preset.edgeJitter());
                ByteBufCodecs.STRING_UTF8.encode(buf, preset.replaceableTag());
                Identifier.STREAM_CODEC.encode(buf, preset.fillBlock());
                ByteBufCodecs.BOOL.encode(buf, preset.terraformSteepSections());
                ByteBufCodecs.BOOL.encode(buf, preset.clearFoliage());
                PALETTE_ENTRY_STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, preset.palette());
            },
            buf -> {
                Identifier id = Identifier.STREAM_CODEC.decode(buf);
                int formatVersion = ByteBufCodecs.VAR_INT.decode(buf);
                String name = ByteBufCodecs.STRING_UTF8.decode(buf);
                String translationKey = ByteBufCodecs.STRING_UTF8.decode(buf);
                long seed = ByteBufCodecs.VAR_LONG.decode(buf);
                int defaultRadius = ByteBufCodecs.VAR_INT.decode(buf);
                double noiseScale = ByteBufCodecs.DOUBLE.decode(buf);
                double edgeJitter = ByteBufCodecs.DOUBLE.decode(buf);
                String replaceableTag = ByteBufCodecs.STRING_UTF8.decode(buf);
                Identifier fillBlock = Identifier.STREAM_CODEC.decode(buf);
                boolean terraformSteepSections = ByteBufCodecs.BOOL.decode(buf);
                boolean clearFoliage = ByteBufCodecs.BOOL.decode(buf);
                List<PaletteEntry> palette = PALETTE_ENTRY_STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                return new PathPreset(
                        id,
                        formatVersion,
                        name,
                        translationKey,
                        seed,
                        defaultRadius,
                        noiseScale,
                        edgeJitter,
                        replaceableTag,
                        fillBlock,
                        terraformSteepSections,
                        clearFoliage,
                        palette
                );
            }
    );

    public static final StreamCodec<ByteBuf, SyncPresetsPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> PATH_PRESET_STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, payload.presets()),
            buf -> new SyncPresetsPayload(PATH_PRESET_STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf))
    );

    public SyncPresetsPayload {
        Objects.requireNonNull(presets, "presets must not be null");
        presets = List.copyOf(presets);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
