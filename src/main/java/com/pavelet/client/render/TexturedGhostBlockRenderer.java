package com.pavelet.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.pavelet.config.PaveletConfig;
//? if >=26.4 {
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
//?} else {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
*///?}
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
//? if <26.2 {
/*import net.minecraft.client.renderer.LevelRenderer;
*///?}
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Renders semi-transparent textured 3D block holograms using each block's real Minecraft
 * {@link BlockStateModel} quads (honoring active resource packs, modded blocks, and biome tints).
 *
 * <p>Uses a strict two-phase snapshot architecture for thread safety and Vulkan/Sodium/Iris
 * compatibility: world/light/tint data is extracted on the main thread during
 * {@code AFTER_BLOCK_OUTLINE_EXTRACTION} and submitted as a single batched
 * translucent custom-geometry pass during {@code LevelRenderEvents.COLLECT_SUBMITS}.
 */
public final class TexturedGhostBlockRenderer {

    public static final int FACE_UP = 1 << 0;
    public static final int FACE_NORTH = 1 << 1;
    public static final int FACE_SOUTH = 1 << 2;
    public static final int FACE_EAST = 1 << 3;
    public static final int FACE_WEST = 1 << 4;

    public static final float SURFACE_OFFSET_Y = 0.015f;
    public static final float SIDE_OUTWARD_BIAS = 0.003f;
    public static final float HOVER_OPACITY_BOOST = 0.10f;
    public static final float MAX_EFFECTIVE_OPACITY = 0.90f;
    public static final Identifier TINTED_WHITE_TEXTURE =
            Identifier.fromNamespaceAndPath("pavelet", "textures/misc/white.png");
    private static final int MIN_HOLOGRAM_BLOCK_LIGHT = 6;

    private static final Direction[] HORIZONTAL_DIRECTIONS = {
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private static boolean registered = false;
    private static volatile List<GhostBlockEntry> extractedBlocks = List.of();
    private static volatile List<TintedBlockEntry> extractedTintedBlocks = List.of();
    private static volatile int lastSubmittedBlockCount = 0;
    private static volatile int lastSubmittedQuadCount = 0;
    private static volatile int lastSubmittedTintedBlockCount = 0;
    private static volatile int lastSubmittedTintedQuadCount = 0;

    /**
     * Immutable per-block render snapshot populated on the main thread during extraction.
     */
    public record GhostBlockEntry(
            BlockPos pos,
            BlockState targetState,
            int exposedFaceMask,
            int packedLight,
            int[] tintRgbByIndex,
            float opacity,
            boolean hovered
    ) {}

    /**
     * Immutable per-block tinted-box snapshot populated on the main thread during extraction
     * and submitted via {@link RenderTypes#entityTranslucent} for Sodium/Iris shader compatibility.
     */
    public record TintedBlockEntry(
            BlockPos pos,
            int rgb,
            int alpha,
            int exposedFaceMask,
            int packedLight
    ) {}

    private TexturedGhostBlockRenderer() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        LevelRenderEvents.COLLECT_SUBMITS.register(TexturedGhostBlockRenderer::submitGhostBlocks);
    }

    /**
     * Clears any queued ghost block entries (called at the start of every extraction frame).
     */
    public static void clear() {
        extractedBlocks = List.of();
        extractedTintedBlocks = List.of();
    }

    /**
     * Fully resets extracted snapshot and telemetry counters (called on disconnect or dimension switch).
     */
    public static void reset() {
        extractedBlocks = List.of();
        extractedTintedBlocks = List.of();
        lastSubmittedBlockCount = 0;
        lastSubmittedQuadCount = 0;
        lastSubmittedTintedBlockCount = 0;
        lastSubmittedTintedQuadCount = 0;
    }

    /**
     * Replaces the current frame's extracted snapshot with an immutable copy.
     */
    public static void setExtractedBlocks(List<GhostBlockEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            extractedBlocks = List.of();
        } else {
            extractedBlocks = List.copyOf(entries);
        }
    }

    /**
     * Replaces the current frame's extracted tinted-box snapshot with an immutable copy.
     */
    public static void setExtractedTintedBlocks(List<TintedBlockEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            extractedTintedBlocks = List.of();
        } else {
            extractedTintedBlocks = List.copyOf(entries);
        }
    }

    /**
     * Returns the number of textured ghost blocks submitted in the most recent render pass.
     */
    public static int getLastSubmittedBlockCount() {
        return lastSubmittedBlockCount;
    }

    /**
     * Returns the number of textured quads submitted in the most recent render pass.
     */
    public static int getLastSubmittedQuadCount() {
        return lastSubmittedQuadCount;
    }

    /**
     * Returns the number of shader-safe tinted ghost blocks submitted in the most recent render pass.
     */
    public static int getLastSubmittedTintedBlockCount() {
        return lastSubmittedTintedBlockCount;
    }

    /**
     * Returns the number of shader-safe tinted quads submitted in the most recent render pass.
     */
    public static int getLastSubmittedTintedQuadCount() {
        return lastSubmittedTintedQuadCount;
    }

    /**
     * Computes the translucent vertex alpha (35..220) for tinted ghost boxes from the effective opacity.
     */
    public static int computeTintedAlpha(float effectiveOpacity) {
        float clamped = Float.isNaN(effectiveOpacity) || Float.isInfinite(effectiveOpacity)
                ? PaveletConfig.DEFAULT_GHOST_OPACITY
                : Math.clamp(effectiveOpacity, PaveletConfig.MIN_GHOST_OPACITY, MAX_EFFECTIVE_OPACITY);
        return Math.clamp(Math.round(clamped * 255.0f * 0.75f), 35, 220);
    }

    /**
     * Extracts a thread-safe {@link TintedBlockEntry} on the main client thread using exposed-face culling
     * and ambient surface light for shader-compatible tinted hologram rendering.
     */
    public static TintedBlockEntry createTintedEntry(
            Minecraft client,
            BlockPos pos,
            int baseTintArgb,
            float effectiveOpacity,
            Map<BlockPos, BlockState> plannedStates
    ) {
        int exposedFaceMask = computeExposedFaceMask(pos, neighbor -> {
            if (plannedStates != null && plannedStates.containsKey(neighbor)) {
                return true;
            }
            return client.level != null && client.level.getBlockState(neighbor).isSolidRender();
        });
        int packedLight = resolveSurfaceLight(client, pos);
        int alpha = computeTintedAlpha(effectiveOpacity);
        return new TintedBlockEntry(
                pos.immutable(),
                baseTintArgb & 0xFFFFFF,
                alpha,
                exposedFaceMask,
                packedLight
        );
    }

    /**
     * Extracts a thread-safe {@link GhostBlockEntry} on the main client thread using live level state,
     * biome tinting, ambient light above the surface, and smart exposed-face culling.
     */
    public static GhostBlockEntry createEntry(
            Minecraft client,
            BlockPos pos,
            BlockState targetState,
            Map<BlockPos, BlockState> plannedStates,
            float effectiveOpacity,
            boolean hovered
    ) {
        int exposedFaceMask = computeExposedFaceMask(pos, neighbor -> {
            if (plannedStates != null && plannedStates.containsKey(neighbor)) {
                return true;
            }
            return client.level != null && client.level.getBlockState(neighbor).isSolidRender();
        });

        int packedLight = resolveSurfaceLight(client, pos);
        int[] tintRgb = resolveBiomeTints(client, pos, targetState);

        return new GhostBlockEntry(
                pos.immutable(),
                targetState,
                exposedFaceMask,
                packedLight,
                tintRgb,
                effectiveOpacity,
                hovered
        );
    }

    /**
     * Computes which faces should be emitted for a ghost block:
     * UP is always enabled; horizontal faces are enabled only when facing open/non-opaque space
     * and not bordering another planned ghost block at the same elevation.
     */
    public static int computeExposedFaceMask(BlockPos pos, Predicate<BlockPos> isNeighborOpaqueOrPlanned) {
        int mask = FACE_UP;
        if (pos == null || isNeighborOpaqueOrPlanned == null) {
            return mask | FACE_NORTH | FACE_SOUTH | FACE_EAST | FACE_WEST;
        }
        if (!isNeighborOpaqueOrPlanned.test(pos.north())) {
            mask |= FACE_NORTH;
        }
        if (!isNeighborOpaqueOrPlanned.test(pos.south())) {
            mask |= FACE_SOUTH;
        }
        if (!isNeighborOpaqueOrPlanned.test(pos.east())) {
            mask |= FACE_EAST;
        }
        if (!isNeighborOpaqueOrPlanned.test(pos.west())) {
            mask |= FACE_WEST;
        }
        return mask;
    }

    /**
     * Checks whether a given {@link Direction} is exposed in the provided face bitmask.
     */
    public static boolean isFaceExposed(int mask, Direction dir) {
        if (dir == null) {
            return true;
        }
        return switch (dir) {
            case UP -> (mask & FACE_UP) != 0;
            case NORTH -> (mask & FACE_NORTH) != 0;
            case SOUTH -> (mask & FACE_SOUTH) != 0;
            case EAST -> (mask & FACE_EAST) != 0;
            case WEST -> (mask & FACE_WEST) != 0;
            case DOWN -> false;
        };
    }

    /**
     * Performs front-face culling for outer horizontal block sides using camera-relative block origin
     * ({@code dx = blockX - camX}, {@code dz = blockZ - camZ}) so exposed back-facing sides on slopes
     * or bridges never bleed through the translucent hologram from behind.
     */
    public static boolean isSideFacingCamera(Direction dir, float dx, float dz) {
        if (dir == null || !dir.getAxis().isHorizontal()) {
            return true;
        }
        return switch (dir) {
            case NORTH -> dz >= -0.01f;
            case SOUTH -> (dz + 1.0f) <= 0.01f;
            case WEST -> dx >= -0.01f;
            case EAST -> (dx + 1.0f) <= 0.01f;
            default -> true;
        };
    }

    /**
     * Calculates the vertical lift needed so that any block model (including shorter blocks like
     * Dirt Path at 15/16 or bottom slabs at 8/16) renders cleanly above an existing full ground block
     * with its top surface resting at {@code Y + 1.0 + SURFACE_OFFSET_Y}.
     */
    public static float computeSurfaceLiftY(float modelMaxY) {
        if (Float.isNaN(modelMaxY) || Float.isInfinite(modelMaxY)) {
            return SURFACE_OFFSET_Y;
        }
        float clampedMaxY = Math.clamp(modelMaxY, 0.0625f, 1.0f);
        return (1.0f - clampedMaxY) + SURFACE_OFFSET_Y;
    }

    /**
     * Computes the final alpha opacity for a ghost block, adding a subtle boost when hovered by crosshair.
     */
    public static float computeEffectiveOpacity(float baseOpacity, boolean hovered) {
        float base = Float.isNaN(baseOpacity) || Float.isInfinite(baseOpacity)
                ? PaveletConfig.DEFAULT_GHOST_OPACITY
                : Math.clamp(baseOpacity, PaveletConfig.MIN_GHOST_OPACITY, PaveletConfig.MAX_GHOST_OPACITY);
        return hovered ? Math.min(MAX_EFFECTIVE_OPACITY, base + HOVER_OPACITY_BOOST) : base;
    }

    /**
     * Merges a quad's emissive light level into packed Minecraft light coordinates without reducing sky light.
     */
    public static int applyLightEmission(int packedLight, int lightEmission) {
        if (lightEmission <= 0) {
            return packedLight;
        }
        int clampedEmission = Math.min(15, lightEmission);
        int blockLight = Math.max((packedLight >> 4) & 0xF, clampedEmission);
        int skyLight = (packedLight >> 20) & 0xF;
        return (skyLight << 20) | (blockLight << 4);
    }

    private static int resolveSurfaceLight(Minecraft client, BlockPos pos) {
        if (client.level == null) {
            return LightCoordsUtil.FULL_BRIGHT;
        }
        //? if >=26.2 {
        int packed = LightCoordsUtil.getLightCoords(client.level, pos.above());
        //?} else {
        /*int packed = LevelRenderer.getLightCoords(client.level, pos.above());
        *///?}
        int blockLight = Math.max((packed >> 4) & 0xF, MIN_HOLOGRAM_BLOCK_LIGHT);
        int skyLight = (packed >> 20) & 0xF;
        return (skyLight << 20) | (blockLight << 4);
    }

    private static int[] resolveBiomeTints(Minecraft client, BlockPos pos, BlockState state) {
        if (client.level == null || state == null) {
            return null;
        }
        BlockColors blockColors = client.getBlockColors();
        List<BlockTintSource> sources = blockColors.getTintSources(state);
        if (sources == null || sources.isEmpty()) {
            return null;
        }
        int[] tints = new int[sources.size()];
        for (int i = 0; i < sources.size(); i++) {
            BlockTintSource src = sources.get(i);
            tints[i] = src != null ? (src.colorInWorld(state, client.level, pos) & 0xFFFFFF) : 0xFFFFFF;
        }
        return tints;
    }

    //? if >=26.4 {
    private static void submitGhostBlocks(LevelSubmitContext context) {
    //?} else {
    /*private static void submitGhostBlocks(LevelRenderContext context) {
    *///?}
        List<GhostBlockEntry> entries = extractedBlocks;
        List<TintedBlockEntry> tintedEntries = extractedTintedBlocks;
        boolean hasTextured = entries != null && !entries.isEmpty();
        boolean hasTinted = tintedEntries != null && !tintedEntries.isEmpty();

        if ((!hasTextured && !hasTinted) || context == null || context.levelState() == null
                || context.levelState().cameraRenderState == null) {
            lastSubmittedBlockCount = 0;
            lastSubmittedQuadCount = 0;
            lastSubmittedTintedBlockCount = 0;
            lastSubmittedTintedQuadCount = 0;
            return;
        }

        Vec3 cameraPos = context.levelState().cameraRenderState.pos;

        if (hasTextured) {
            submitTexturedPass(context, entries, cameraPos);
        } else {
            lastSubmittedBlockCount = 0;
            lastSubmittedQuadCount = 0;
        }

        if (hasTinted) {
            submitTintedPass(context, tintedEntries, cameraPos);
        } else {
            lastSubmittedTintedBlockCount = 0;
            lastSubmittedTintedQuadCount = 0;
        }
    }

    private static void submitTexturedPass(
            //? if >=26.4 {
            LevelSubmitContext context,
            //?} else {
            /*LevelRenderContext context,
            *///?}
            List<GhostBlockEntry> entries,
            Vec3 cameraPos
    ) {
        Minecraft client = Minecraft.getInstance();
        if (client.getModelManager() == null) {
            lastSubmittedBlockCount = 0;
            lastSubmittedQuadCount = 0;
            return;
        }

        BlockStateModelSet modelSet = client.getModelManager().getBlockStateModelSet();
        RenderType renderType = RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, false);

        final int[] counters = new int[2]; // [0] = blocks rendered, [1] = quads emitted
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), renderType, (pose, consumer) -> {
            RandomSource random = RandomSource.create();
            List<BlockStateModelPart> parts = new ArrayList<>(4);

            for (GhostBlockEntry entry : entries) {
                BlockState state = entry.targetState();
                if (state == null || state.isAir()) {
                    continue;
                }
                BlockStateModel model = modelSet.get(state);
                if (model == null) {
                    continue;
                }

                parts.clear();
                random.setSeed(Mth.getSeed(entry.pos()));
                model.collectParts(random, parts);
                if (parts.isEmpty()) {
                    continue;
                }

                float modelMaxY = computeModelMaxY(parts);
                float liftY = computeSurfaceLiftY(modelMaxY);
                float dx = (float) (entry.pos().getX() - cameraPos.x);
                float dy = (float) (entry.pos().getY() - cameraPos.y) + liftY;
                float dz = (float) (entry.pos().getZ() - cameraPos.z);
                int alphaInt = Math.clamp(Math.round(entry.opacity() * 255.0f), 20, 245);
                int emittedForBlock = 0;

                for (BlockStateModelPart part : parts) {
                    // 1. Always emit culled UP quads (top face of full blocks)
                    List<BakedQuad> upQuads = part.getQuads(Direction.UP);
                    for (int i = 0; i < upQuads.size(); i++) {
                        if (emitQuad(pose, consumer, upQuads.get(i), entry, dx, dy, dz, alphaInt, false, i)) {
                            emittedForBlock++;
                        }
                    }

                    // 2. Emit unculled quads (e.g., Dirt Path top at 15/16, slabs, stairs, custom shapes)
                    List<BakedQuad> unculledQuads = part.getQuads(null);
                    int[] unculledDirLayers = new int[6];
                    for (int i = 0; i < unculledQuads.size(); i++) {
                        BakedQuad quad = unculledQuads.get(i);
                        Direction quadDir = quad.direction();
                        if (quadDir == Direction.DOWN) {
                            continue;
                        }
                        int layerIdx = quadDir != null ? unculledDirLayers[quadDir.ordinal()] : 0;
                        if (quadDir != null && quadDir.getAxis().isHorizontal()) {
                            boolean outerBoundary = isQuadOnOuterBoundary(quad, quadDir);
                            if (outerBoundary && (!isFaceExposed(entry.exposedFaceMask(), quadDir)
                                    || !isSideFacingCamera(quadDir, dx, dz))) {
                                continue;
                            }
                            if (emitQuad(pose, consumer, quad, entry, dx, dy, dz, alphaInt, outerBoundary, layerIdx)) {
                                emittedForBlock++;
                                unculledDirLayers[quadDir.ordinal()]++;
                            }
                        } else {
                            if (emitQuad(pose, consumer, quad, entry, dx, dy, dz, alphaInt, false, layerIdx)) {
                                emittedForBlock++;
                                if (quadDir != null) {
                                    unculledDirLayers[quadDir.ordinal()]++;
                                }
                            }
                        }
                    }

                    // 3. Emit culled horizontal side quads ONLY on exposed, camera-facing air/ledge faces
                    for (Direction dir : HORIZONTAL_DIRECTIONS) {
                        if (!isFaceExposed(entry.exposedFaceMask(), dir) || !isSideFacingCamera(dir, dx, dz)) {
                            continue;
                        }
                        List<BakedQuad> sideQuads = part.getQuads(dir);
                        for (int i = 0; i < sideQuads.size(); i++) {
                            if (emitQuad(pose, consumer, sideQuads.get(i), entry, dx, dy, dz, alphaInt, true, i)) {
                                emittedForBlock++;
                            }
                        }
                    }
                }

                if (emittedForBlock > 0) {
                    counters[0]++;
                    counters[1] += emittedForBlock;
                }
            }
            lastSubmittedBlockCount = counters[0];
            lastSubmittedQuadCount = counters[1];
        });
    }

    private static void submitTintedPass(
            //? if >=26.4 {
            LevelSubmitContext context,
            //?} else {
            /*LevelRenderContext context,
            *///?}
            List<TintedBlockEntry> tintedEntries,
            Vec3 cameraPos
    ) {
        RenderType renderType = RenderTypes.entityTranslucent(TINTED_WHITE_TEXTURE, false);

        final int[] counters = new int[2]; // [0] = blocks rendered, [1] = quads emitted
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), renderType, (pose, consumer) -> {
            for (TintedBlockEntry entry : tintedEntries) {
                float dx = (float) (entry.pos().getX() - cameraPos.x);
                float dy = (float) (entry.pos().getY() - cameraPos.y);
                float dz = (float) (entry.pos().getZ() - cameraPos.z);
                float yTop = dy + 1.0f + SURFACE_OFFSET_Y;

                int r = (entry.rgb() >> 16) & 0xFF;
                int g = (entry.rgb() >> 8) & 0xFF;
                int b = entry.rgb() & 0xFF;
                int a = entry.alpha();
                int light = entry.packedLight();
                int emittedForBlock = 0;

                // Top face (UP): lifted +SURFACE_OFFSET_Y above solid ground to prevent shader depth occlusion
                emitTintedQuad(pose, consumer,
                        dx, yTop, dz,
                        dx, yTop, dz + 1.0f,
                        dx + 1.0f, yTop, dz + 1.0f,
                        dx + 1.0f, yTop, dz,
                        r, g, b, a, light, 0.0f, 1.0f, 0.0f);
                emittedForBlock++;

                // Exposed, camera-facing outer horizontal sides
                for (Direction dir : HORIZONTAL_DIRECTIONS) {
                    if (!isFaceExposed(entry.exposedFaceMask(), dir) || !isSideFacingCamera(dir, dx, dz)) {
                        continue;
                    }
                    switch (dir) {
                        case NORTH -> {
                            float z = dz - SIDE_OUTWARD_BIAS;
                            emitTintedQuad(pose, consumer,
                                    dx + 1.0f, yTop, z,
                                    dx + 1.0f, dy, z,
                                    dx, dy, z,
                                    dx, yTop, z,
                                    r, g, b, a, light, 0.0f, 0.0f, -1.0f);
                        }
                        case SOUTH -> {
                            float z = dz + 1.0f + SIDE_OUTWARD_BIAS;
                            emitTintedQuad(pose, consumer,
                                    dx, yTop, z,
                                    dx, dy, z,
                                    dx + 1.0f, dy, z,
                                    dx + 1.0f, yTop, z,
                                    r, g, b, a, light, 0.0f, 0.0f, 1.0f);
                        }
                        case WEST -> {
                            float x = dx - SIDE_OUTWARD_BIAS;
                            emitTintedQuad(pose, consumer,
                                    x, yTop, dz,
                                    x, dy, dz,
                                    x, dy, dz + 1.0f,
                                    x, yTop, dz + 1.0f,
                                    r, g, b, a, light, -1.0f, 0.0f, 0.0f);
                        }
                        case EAST -> {
                            float x = dx + 1.0f + SIDE_OUTWARD_BIAS;
                            emitTintedQuad(pose, consumer,
                                    x, yTop, dz + 1.0f,
                                    x, dy, dz + 1.0f,
                                    x, dy, dz,
                                    x, yTop, dz,
                                    r, g, b, a, light, 1.0f, 0.0f, 0.0f);
                        }
                        default -> {
                            continue;
                        }
                    }
                    emittedForBlock++;
                }

                if (emittedForBlock > 0) {
                    counters[0]++;
                    counters[1] += emittedForBlock;
                }
            }
            lastSubmittedTintedBlockCount = counters[0];
            lastSubmittedTintedQuadCount = counters[1];
        });
    }

    private static void emitTintedQuad(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            int packedLight,
            float nx, float ny, float nz
    ) {
        consumer.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, nx, ny, nz);
        consumer.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, nx, ny, nz);
    }

    private static float computeModelMaxY(List<BlockStateModelPart> parts) {
        float maxY = Float.NEGATIVE_INFINITY;
        for (int p = 0; p < parts.size(); p++) {
            BlockStateModelPart part = parts.get(p);
            maxY = scanQuadsMaxY(part.getQuads(Direction.UP), maxY);
            maxY = scanQuadsMaxY(part.getQuads(null), maxY);
            for (Direction dir : HORIZONTAL_DIRECTIONS) {
                maxY = scanQuadsMaxY(part.getQuads(dir), maxY);
            }
        }
        return maxY == Float.NEGATIVE_INFINITY ? 1.0f : maxY;
    }

    private static float scanQuadsMaxY(List<BakedQuad> quads, float currentMaxY) {
        float maxY = currentMaxY;
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            for (int v = 0; v < BakedQuad.VERTEX_COUNT; v++) {
                float y = quad.position(v).y();
                if (y > maxY) {
                    maxY = y;
                }
            }
        }
        return maxY;
    }

    private static boolean isQuadOnOuterBoundary(BakedQuad quad, Direction dir) {
        return switch (dir) {
            case NORTH -> allVerticesMatch(quad, v -> v.z() <= 0.01f);
            case SOUTH -> allVerticesMatch(quad, v -> v.z() >= 0.99f);
            case WEST -> allVerticesMatch(quad, v -> v.x() <= 0.01f);
            case EAST -> allVerticesMatch(quad, v -> v.x() >= 0.99f);
            default -> false;
        };
    }

    private static boolean allVerticesMatch(BakedQuad quad, Predicate<Vector3fc> predicate) {
        for (int v = 0; v < BakedQuad.VERTEX_COUNT; v++) {
            if (!predicate.test(quad.position(v))) {
                return false;
            }
        }
        return true;
    }

    private static boolean emitQuad(
            PoseStack.Pose pose,
            VertexConsumer consumer,
            BakedQuad quad,
            GhostBlockEntry entry,
            float dx,
            float dy,
            float dz,
            int alphaInt,
            boolean applyHorizontalOutwardBias,
            int layerIndex
    ) {
        BakedQuad.MaterialInfo mat = quad.materialInfo();
        // Skip quads baked against non-block atlases to avoid mismatched UV sampling
        if (mat.sprite() != null && !TextureAtlas.LOCATION_BLOCKS.equals(mat.sprite().atlasLocation())) {
            return false;
        }

        int r = 255;
        int g = 255;
        int b = 255;
        if (mat.isTinted()) {
            int tintIdx = mat.tintIndex();
            int[] tints = entry.tintRgbByIndex();
            if (tints != null && tintIdx >= 0 && tintIdx < tints.length) {
                int rgb = tints[tintIdx];
                r = (rgb >> 16) & 0xFF;
                g = (rgb >> 8) & 0xFF;
                b = rgb & 0xFF;
            }
        }

        Direction quadDir = quad.direction();
        float biasX = 0.0f;
        float biasY = 0.0f;
        float biasZ = 0.0f;
        if (applyHorizontalOutwardBias && quadDir != null && quadDir.getAxis().isHorizontal()) {
            biasX = quadDir.getStepX() * SIDE_OUTWARD_BIAS;
            biasZ = quadDir.getStepZ() * SIDE_OUTWARD_BIAS;
        }
        // Subtle micro-layer separation prevents z-fighting on multi-layer overlay blocks (e.g. Grass Block sides)
        if (layerIndex > 0 && quadDir != null) {
            float layerOffset = Math.min(layerIndex, 4) * 0.0005f;
            biasX += quadDir.getStepX() * layerOffset;
            biasY += quadDir.getStepY() * layerOffset;
            biasZ += quadDir.getStepZ() * layerOffset;
        }

        float nx = 0.0f;
        float ny = 1.0f;
        float nz = 0.0f;
        //? if >=26.3 {
        Direction shadeDir = mat.shadeDirectionOverride() != null ? mat.shadeDirectionOverride() : quadDir;
        if (shadeDir != null) {
            Vector3fc unit = shadeDir.getUnitVec3f();
            nx = unit.x();
            ny = unit.y();
            nz = unit.z();
        }
        //?} else {
        /*if (mat.shade() && quadDir != null) {
            Vector3fc unit = quadDir.getUnitVec3f();
            nx = unit.x();
            ny = unit.y();
            nz = unit.z();
        }
        *///?}

        int quadLight = applyLightEmission(entry.packedLight(), mat.lightEmission());

        for (int v = 0; v < BakedQuad.VERTEX_COUNT; v++) {
            Vector3fc pos = quad.position(v);
            long packedUv = quad.packedUV(v);
            float u = UVPair.unpackU(packedUv);
            float vCoord = UVPair.unpackV(packedUv);

            consumer.addVertex(pose, dx + pos.x() + biasX, dy + pos.y() + biasY, dz + pos.z() + biasZ)
                    .setColor(r, g, b, alphaInt)
                    .setUv(u, vCoord)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(quadLight)
                    .setNormal(pose, nx, ny, nz);
        }
        return true;
    }
}
