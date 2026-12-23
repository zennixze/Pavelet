package com.pavelet.network.s2c;

import com.pavelet.config.PaveletConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-to-client payload syncing server-authoritative gameplay rules so remote clients
 * render accurate Gameplay tab values, sufficiency rails, HUD costs, and waypoint limits.
 */
public record SyncServerConfigPayload(
        int ticksPerBatch,
        int maxSegmentLength,
        int maxTotalPathLength,
        boolean requireMaterialsInSurvival,
        boolean consumeToolDurability,
        boolean survivalProximityMode,
        double survivalReachDistance,
        int survivalBlocksPerSecond,
        boolean requireCorrectToolType,
        boolean protectCoreZone,
        String defaultTool,
        int defaultRadius,
        boolean allowSurvivalAutoBuild
) implements CustomPacketPayload {

    public static final Type<SyncServerConfigPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("pavelet", "sync_server_config"));

    public static final StreamCodec<ByteBuf, SyncServerConfigPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                ByteBufCodecs.VAR_INT.encode(buf, payload.ticksPerBatch());
                ByteBufCodecs.VAR_INT.encode(buf, payload.maxSegmentLength());
                ByteBufCodecs.VAR_INT.encode(buf, payload.maxTotalPathLength());
                ByteBufCodecs.BOOL.encode(buf, payload.requireMaterialsInSurvival());
                ByteBufCodecs.BOOL.encode(buf, payload.consumeToolDurability());
                ByteBufCodecs.BOOL.encode(buf, payload.survivalProximityMode());
                ByteBufCodecs.DOUBLE.encode(buf, payload.survivalReachDistance());
                ByteBufCodecs.VAR_INT.encode(buf, payload.survivalBlocksPerSecond());
                ByteBufCodecs.BOOL.encode(buf, payload.requireCorrectToolType());
                ByteBufCodecs.BOOL.encode(buf, payload.protectCoreZone());
                ByteBufCodecs.STRING_UTF8.encode(buf, payload.defaultTool());
                ByteBufCodecs.VAR_INT.encode(buf, payload.defaultRadius());
                ByteBufCodecs.BOOL.encode(buf, payload.allowSurvivalAutoBuild());
            },
            buf -> new SyncServerConfigPayload(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.DOUBLE.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf)
            )
    );

    public SyncServerConfigPayload {
        ticksPerBatch = Math.clamp(ticksPerBatch, 5, 500);
        maxSegmentLength = Math.max(1, maxSegmentLength);
        maxTotalPathLength = Math.max(1, maxTotalPathLength);
        survivalReachDistance = Math.clamp(survivalReachDistance, 2.0, 6.0);
        survivalBlocksPerSecond = Math.clamp(survivalBlocksPerSecond, 1, 10);
        defaultTool = (defaultTool == null || defaultTool.isBlank()) ? "minecraft:wooden_shovel" : defaultTool.trim();
        defaultRadius = Math.clamp(defaultRadius, 1, 5);
    }

    public static SyncServerConfigPayload fromConfig(PaveletConfig config) {
        PaveletConfig cfg = config != null ? config : PaveletConfig.getInstance();
        return new SyncServerConfigPayload(
                cfg.ticksPerBatch,
                cfg.maxSegmentLength,
                cfg.maxTotalPathLength,
                cfg.requireMaterialsInSurvival,
                cfg.consumeToolDurability,
                cfg.survivalProximityMode,
                cfg.survivalReachDistance,
                cfg.survivalBlocksPerSecond,
                cfg.requireCorrectToolType,
                cfg.protectCoreZone,
                cfg.defaultTool,
                cfg.defaultRadius,
                cfg.allowSurvivalAutoBuild
        );
    }

    /**
     * Produces an effective PaveletConfig view overlaying server gameplay rules onto local client preferences.
     */
    public PaveletConfig toEffectiveConfig(PaveletConfig localBase) {
        PaveletConfig effective = new PaveletConfig();
        if (localBase != null) {
            effective.showWaypointPreview = localBase.showWaypointPreview;
            effective.showWaypointWidthPreview = localBase.showWaypointWidthPreview;
            effective.showDynamicGhostLine = localBase.showDynamicGhostLine;
            effective.ghostBlockStyle = localBase.ghostBlockStyle;
            effective.ghostBlockOpacity = localBase.ghostBlockOpacity;
            effective.showGhostBlockFills = localBase.showGhostBlockFills;
            effective.showCoopPreviews = localBase.showCoopPreviews;
            effective.showContextualHud = localBase.showContextualHud;
            effective.showActionBarFeedback = localBase.showActionBarFeedback;
            effective.interceptMouseScroll = localBase.interceptMouseScroll;
            effective.invertScrollDirection = localBase.invertScrollDirection;
            effective.enableBlueprintAutoPick = localBase.enableBlueprintAutoPick;
            effective.defaultTool = localBase.defaultTool;
            effective.defaultRadius = localBase.defaultRadius;
        }
        effective.ticksPerBatch = this.ticksPerBatch;
        effective.maxSegmentLength = this.maxSegmentLength;
        effective.maxTotalPathLength = this.maxTotalPathLength;
        effective.requireMaterialsInSurvival = this.requireMaterialsInSurvival;
        effective.consumeToolDurability = this.consumeToolDurability;
        effective.survivalProximityMode = this.survivalProximityMode;
        effective.survivalReachDistance = this.survivalReachDistance;
        effective.survivalBlocksPerSecond = this.survivalBlocksPerSecond;
        effective.requireCorrectToolType = this.requireCorrectToolType;
        effective.protectCoreZone = this.protectCoreZone;
        effective.allowSurvivalAutoBuild = this.allowSurvivalAutoBuild;
        effective.validate();
        return effective;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
