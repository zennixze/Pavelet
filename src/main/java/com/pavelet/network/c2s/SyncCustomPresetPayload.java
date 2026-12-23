package com.pavelet.network.c2s;

import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PresetValidator;
import com.pavelet.network.s2c.SyncPresetsPayload;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;

/**
 * Client-to-server payload sending a player's active personal path preset definition
 * for strict server-side validation and session-scoped activation.
 */
public record SyncCustomPresetPayload(PathPreset preset) implements CustomPacketPayload {

    public static final Type<SyncCustomPresetPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_custom_preset"));

    private static final StreamCodec<ByteBuf, String> BOUNDED_NAME_CODEC =
            ByteBufCodecs.stringUtf8(PresetValidator.MAX_NAME_LENGTH);
    private static final StreamCodec<ByteBuf, String> BOUNDED_TRANSLATION_KEY_CODEC =
            ByteBufCodecs.stringUtf8(PresetValidator.MAX_TRANSLATION_KEY_LENGTH);
    private static final StreamCodec<ByteBuf, String> BOUNDED_TAG_CODEC =
            ByteBufCodecs.stringUtf8(PresetValidator.MAX_TAG_LENGTH);
    private static final StreamCodec<ByteBuf, List<PaletteEntry>> BOUNDED_PALETTE_CODEC =
            SyncPresetsPayload.PALETTE_ENTRY_STREAM_CODEC.apply(ByteBufCodecs.list(PresetValidator.MAX_PALETTE_ENTRIES));

    public static final StreamCodec<ByteBuf, SyncCustomPresetPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                PathPreset preset = payload.preset();
                Identifier.STREAM_CODEC.encode(buf, preset.id());
                ByteBufCodecs.VAR_INT.encode(buf, preset.formatVersion());
                BOUNDED_NAME_CODEC.encode(buf, truncate(preset.name(), PresetValidator.MAX_NAME_LENGTH));
                BOUNDED_TRANSLATION_KEY_CODEC.encode(buf, truncate(preset.translationKey(), PresetValidator.MAX_TRANSLATION_KEY_LENGTH));
                ByteBufCodecs.VAR_LONG.encode(buf, preset.seed());
                ByteBufCodecs.VAR_INT.encode(buf, preset.defaultRadius());
                ByteBufCodecs.DOUBLE.encode(buf, preset.noiseScale());
                ByteBufCodecs.DOUBLE.encode(buf, preset.edgeJitter());
                BOUNDED_TAG_CODEC.encode(buf, truncate(preset.replaceableTag(), PresetValidator.MAX_TAG_LENGTH));
                Identifier.STREAM_CODEC.encode(buf, preset.fillBlock());
                ByteBufCodecs.BOOL.encode(buf, preset.terraformSteepSections());
                ByteBufCodecs.BOOL.encode(buf, preset.clearFoliage());
                List<PaletteEntry> palette = preset.palette();
                if (palette.size() > PresetValidator.MAX_PALETTE_ENTRIES) {
                    palette = palette.subList(0, PresetValidator.MAX_PALETTE_ENTRIES);
                }
                BOUNDED_PALETTE_CODEC.encode(buf, palette);
            },
            buf -> {
                Identifier id = Identifier.STREAM_CODEC.decode(buf);
                int formatVersion = ByteBufCodecs.VAR_INT.decode(buf);
                String name = BOUNDED_NAME_CODEC.decode(buf);
                String translationKey = BOUNDED_TRANSLATION_KEY_CODEC.decode(buf);
                long seed = ByteBufCodecs.VAR_LONG.decode(buf);
                int defaultRadius = ByteBufCodecs.VAR_INT.decode(buf);
                double noiseScale = ByteBufCodecs.DOUBLE.decode(buf);
                double edgeJitter = ByteBufCodecs.DOUBLE.decode(buf);
                String replaceableTag = BOUNDED_TAG_CODEC.decode(buf);
                Identifier fillBlock = Identifier.STREAM_CODEC.decode(buf);
                boolean terraformSteepSections = ByteBufCodecs.BOOL.decode(buf);
                boolean clearFoliage = ByteBufCodecs.BOOL.decode(buf);
                List<PaletteEntry> palette = BOUNDED_PALETTE_CODEC.decode(buf);
                return new SyncCustomPresetPayload(new PathPreset(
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
                ));
            }
    );

    public SyncCustomPresetPayload {
        Objects.requireNonNull(preset, "preset must not be null");
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
