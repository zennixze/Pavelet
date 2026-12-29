package com.pavelet.data.attachment;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.pavelet.config.PaveletConfig;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Player state data attachment persisting tool settings and active preset.
 */
public record PlayerPaveletData(
        boolean enabled,
        Identifier activePreset,
        int radiusOverride,
        Identifier boundTool
) {

    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 5;

    public static final Identifier DEFAULT_PRESET = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
    public static final Identifier DEFAULT_BOUND_TOOL = Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel");

    public static final PlayerPaveletData DEFAULT = new PlayerPaveletData(
            false,
            DEFAULT_PRESET,
            3,
            DEFAULT_BOUND_TOOL
    );

    public static PlayerPaveletData createDefault() {
        return new PlayerPaveletData(
                false,
                DEFAULT_PRESET,
                PaveletConfig.getInstance().defaultRadius,
                getDefaultBoundTool()
        );
    }

    public static final Codec<PlayerPaveletData> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.BOOL.optionalFieldOf("enabled", false).forGetter(PlayerPaveletData::enabled),
                    Identifier.CODEC.optionalFieldOf("activePreset", DEFAULT_PRESET).forGetter(PlayerPaveletData::activePreset),
                    Codec.INT.optionalFieldOf("radiusOverride", 3).forGetter(PlayerPaveletData::radiusOverride),
                    Identifier.CODEC.optionalFieldOf("boundTool", DEFAULT_BOUND_TOOL).forGetter(PlayerPaveletData::boundTool)
            ).apply(instance, PlayerPaveletData::new)
    );

    public static Identifier getDefaultBoundTool() {
        try {
            String tool = PaveletConfig.getInstance().defaultTool;
            if (tool != null && !tool.isBlank()) {
                Identifier id = Identifier.tryParse(tool);
                if (id != null) return id;
            }
        } catch (Throwable ignored) {}
        return DEFAULT_BOUND_TOOL;
    }

    public static final AttachmentType<PlayerPaveletData> ATTACHMENT = initAttachment();

    private static AttachmentType<PlayerPaveletData> initAttachment() {
        try {
            return AttachmentRegistry.<PlayerPaveletData>builder()
                    .persistent(CODEC)
                    .copyOnDeath()
                    .buildAndRegister(Identifier.fromNamespaceAndPath("pavelet", "player_data"));
        } catch (Throwable ignored) {
            // AttachmentRegistry requires the active Fabric mixin environment; fallback for unit testing
            return null;
        }
    }

    public PlayerPaveletData {
        Objects.requireNonNull(activePreset, "activePreset must not be null");
        Objects.requireNonNull(boundTool, "boundTool must not be null");
        radiusOverride = Math.clamp(radiusOverride, MIN_RADIUS, MAX_RADIUS);
    }

    public PlayerPaveletData withEnabled(boolean newEnabled) {
        return new PlayerPaveletData(newEnabled, this.activePreset, this.radiusOverride, this.boundTool);
    }

    public PlayerPaveletData withPreset(Identifier newPreset) {
        return new PlayerPaveletData(this.enabled, newPreset, this.radiusOverride, this.boundTool);
    }

    public PlayerPaveletData withRadius(int newRadius) {
        return new PlayerPaveletData(this.enabled, this.activePreset, newRadius, this.boundTool);
    }

    public PlayerPaveletData withBoundTool(Identifier newBoundTool) {
        return new PlayerPaveletData(this.enabled, this.activePreset, this.radiusOverride, newBoundTool);
    }
}
