package com.pavelet.client.render;

import com.pavelet.client.hud.MaterialCostEstimator;
import com.pavelet.client.interaction.BlueprintAutoPickHandler;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.client.network.PaveletServerState;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.client.session.ClientActiveBuildState;
import com.pavelet.client.session.ClientWaypointSession;
import com.pavelet.compat.ClientCompat;
import com.pavelet.compat.CommonCompat;
import com.pavelet.config.PaveletConfig;
import com.pavelet.core.math.Point3d;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.network.s2c.SyncCoopWaypointsPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.AbstractLevelRenderContext;
//? if >=26.2 {
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
//?} else {
/*import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
*///?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * High-performance, Vulkan- and Shader-compatible in-world 3D line and wireframe renderer for Pavelet.
 * Uses Minecraft's Gizmos engine to render spline centerlines, boundary rails, beacon pins, and full-width block wireframes.
 */
public final class PaveletWorldRenderer {

    public static final double MAX_RENDER_DISTANCE = 48.0;
    public static final double REACH_DISTANCE = 4.5;
    private static final double SPLINE_STEP = 0.5;
    private static final long COST_CACHE_TTL_MS = 350L;

    private static boolean registered = false;
    private static double cachedSufficientRatio = 1.0;
    private static int cachedRatioWaypoints = -1;
    private static int cachedRatioRadius = -1;
    private static int cachedRatioPresetHash = 0;
    private static int cachedRatioRuleFingerprint = 0;
    private static long cachedRatioTimestamp = 0L;

    private PaveletWorldRenderer() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        TexturedGhostBlockRenderer.register();
        // Emit gizmos during main-thread extraction so level/player reads stay thread-safe
        // and gizmos drain into both live frames and screenshots.
        //? if >=26.2 {
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register(
                (context, hitResult) -> render(context)
        );
        //?} else {
        /*LevelRenderEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register(
                (context, hitResult) -> render(context)
        );
        *///?}
    }

    public static void updateCoopSession(SyncCoopWaypointsPayload payload) {
        PaveletCoopRenderer.updateCoopSession(payload);
    }

    public static void removeCoopSession(UUID builderId) {
        PaveletCoopRenderer.removeCoopSession(builderId);
    }

    public static void clearCoopSessions() {
        PaveletCoopRenderer.clearCoopSessions();
        TexturedGhostBlockRenderer.reset();
    }

    public static void render(AbstractLevelRenderContext context) {
        // Always clear previous frame's textured ghost snapshot before any early return
        TexturedGhostBlockRenderer.clear();

        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null || client.level == null || context == null
                || ClientCompat.getCameraPosition(client) == null) {
            return;
        }
        //? if >=26.2 {
        if (client.levelExtractor == null) {
            return;
        }
        //?} else {
        /*if (client.levelRenderer == null) {
            return;
        }
        *///?}

        if (!ClientInteractionHandler.canUseClientInteraction(player)) {
            return;
        }

        // Bind the per-frame GizmoCollector explicitly so gizmos still route properly
        // even when extraction runs outside Minecraft.runTick() (e.g. GameTest screenshots).
        //? if >=26.2 {
        try (var ignored = client.levelExtractor.collectPerFrameMainThreadGizmos()) {
            renderWithActiveCollector(client, player, context);
        }
        //?} else {
        /*try (var ignored = client.levelRenderer.collectPerFrameGizmos()) {
            renderWithActiveCollector(client, player, context);
        }
        *///?}
    }

    private static void renderWithActiveCollector(
            Minecraft client,
            LocalPlayer player,
            AbstractLevelRenderContext context
    ) {
        PaveletConfig config = PaveletConfig.getInstance();
        List<TexturedGhostBlockRenderer.GhostBlockEntry> ghostEntries = new ArrayList<>();
        List<TexturedGhostBlockRenderer.TintedBlockEntry> tintedEntries = new ArrayList<>();
        Set<BlockPos> queuedPositions = new HashSet<>();
        BlockHitResult blockHitResult = resolveBlockHitResult(client);
        BlockPos rawHoveredBlockPos = blockHitResult != null ? blockHitResult.getBlockPos() : null;

        try {
            // Always render active Survival build 3D guide even if player switches hotbar slots or toggles plotting off
            if (config.showWaypointPreview) {
                renderActiveBuildGuide(client, player, config, blockHitResult, ghostEntries, tintedEntries, queuedPositions);
            }

            PlayerPaveletData data = ClientInteractionHandler.getPlayerData(player);
            if (!data.enabled()) {
                PaveletCoopRenderer.pruneExpiredSessions(System.currentTimeMillis());
                return;
            }

            // Render co-op sessions from nearby team members
            PaveletCoopRenderer.render(context);

            if (!config.showWaypointPreview) {
                return;
            }

            ItemStack held = player.getMainHandItem();
            boolean holdingTool = ClientInteractionHandler.isPaveletActive(held, data);

            ClientWaypointSession session = ClientWaypointSession.getInstance();
            if (!holdingTool && session.isEmpty()) {
                return;
            }

            List<BlockPos> waypoints = session.getWaypoints();
            if (waypoints == null || waypoints.isEmpty()) {
                return;
            }

            PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
            int radius = data.radiusOverride() > 0 ? data.radiusOverride() : effectiveConfig.defaultRadius;
            double reachDistance = effectiveConfig.survivalReachDistance > 0.0
                    ? effectiveConfig.survivalReachDistance : REACH_DISTANCE;
            Vec3 cameraPos = ClientCompat.getCameraPosition(client);
            if (cameraPos == null) {
                return;
            }
            Vec3 playerPos = player.position();
            int totalWp = waypoints.size();

            // 1. Waypoint Beacon Pins & Base Wireframes
            for (int i = 0; i < totalWp; i++) {
                BlockPos wp = waypoints.get(i);
                if (!isWithinDistance(cameraPos, wp, MAX_RENDER_DISTANCE)) {
                    continue;
                }
                int color = (i == 0) ? ARGB.color(255, 0, 255, 100)
                        : ((i == totalWp - 1 && totalWp > 1) ? ARGB.color(255, 0, 212, 255) : ARGB.color(255, 255, 215, 0));

                Vec3 p1 = new Vec3(wp.getX() + 0.5, wp.getY(), wp.getZ() + 0.5);
                Vec3 p2 = new Vec3(wp.getX() + 0.5, wp.getY() + 3.0, wp.getZ() + 0.5);
                Gizmos.line(p1, p2, color, 4.0f);
                Gizmos.cuboid(wp, GizmoStyle.stroke(color, 2.5f));
            }

            // 2. Dynamic Ghost Line to targeted next block
            if (holdingTool && config.showDynamicGhostLine && rawHoveredBlockPos != null) {
                BlockPos lastWp = waypoints.get(totalWp - 1);
                if (!rawHoveredBlockPos.equals(lastWp)) {
                    drawDashedGhostLine(lastWp, rawHoveredBlockPos);
                }
            }

            // 3. Multi-Waypoint Spline Path, Dual Boundary Rails, & Full Road Block Holograms
            if (totalWp >= 2) {
                List<Point3d> samples = session.getOrComputeRenderSamples(SPLINE_STEP);
                PathPreset activePresetObj = PathPresetManager.getClientPreset(data.activePreset());

                double sufficientRatio = 1.0;
                if (!player.isCreative() && !player.getAbilities().instabuild) {
                    sufficientRatio = getCachedSufficientRatio(
                            client, player, waypoints, radius, activePresetObj, data, effectiveConfig);
                }

                int goldColor = ARGB.color(255, 255, 215, 0);
                int electricBlue = ARGB.color(240, 0, 230, 255);
                int deficitFlame = ARGB.color(240, 255, 80, 0);

                for (int i = 0; i < samples.size() - 1; i++) {
                    Point3d p1 = samples.get(i);
                    Point3d p2 = samples.get(i + 1);

                    double dx = p2.x() - p1.x();
                    double dz = p2.z() - p1.z();
                    double len = Math.sqrt(dx * dx + dz * dz);
                    double nx = (len > 1e-4) ? -dz / len : 0.0;
                    double nz = (len > 1e-4) ? dx / len : 1.0;

                    double surfY1 = findSurfaceY(client.level, p1.x(), p1.z(), p1.y());
                    double surfY2 = findSurfaceY(client.level, p2.x(), p2.z(), p2.y());

                    // Centerline
                    Gizmos.line(new Vec3(p1.x(), surfY1, p1.z()), new Vec3(p2.x(), surfY2, p2.z()), goldColor, 3.0f);

                    // Dual Boundary Rails
                    if (radius > 0 && config.showWaypointWidthPreview) {
                        double progress = (double) i / Math.max(1, samples.size() - 1);
                        int railColor = (progress <= sufficientRatio) ? electricBlue : deficitFlame;

                        double lx1 = p1.x() + nx * radius, lz1 = p1.z() + nz * radius;
                        double lx2 = p2.x() + nx * radius, lz2 = p2.z() + nz * radius;
                        double ly1 = findSurfaceY(client.level, lx1, lz1, p1.y());
                        double ly2 = findSurfaceY(client.level, lx2, lz2, p2.y());
                        Gizmos.line(new Vec3(lx1, ly1, lz1), new Vec3(lx2, ly2, lz2), railColor, 2.5f);

                        double rx1 = p1.x() - nx * radius, rz1 = p1.z() - nz * radius;
                        double rx2 = p2.x() - nx * radius, rz2 = p2.z() - nz * radius;
                        double ry1 = findSurfaceY(client.level, rx1, rz1, p1.y());
                        double ry2 = findSurfaceY(client.level, rx2, rz2, p2.y());
                        Gizmos.line(new Vec3(rx1, ry1, rz1), new Vec3(rx2, ry2, rz2), railColor, 2.5f);
                    }
                }

                Map<BlockPos, BlockState> plannedStates =
                        session.getOrComputePlannedStates(client.level, activePresetObj, radius);

                // Render Exact Planned Block Holograms & Wireframes (Unbuilt blocks only)
                renderPlannedBlocks(
                        client,
                        config,
                        plannedStates,
                        cameraPos,
                        playerPos,
                        reachDistance,
                        blockHitResult,
                        2.0f,
                        1.0f,
                        140,
                        ghostEntries,
                        tintedEntries,
                        queuedPositions
                );
            }
        } finally {
            TexturedGhostBlockRenderer.setExtractedBlocks(ghostEntries);
            TexturedGhostBlockRenderer.setExtractedTintedBlocks(tintedEntries);
        }
    }

    /**
     * Renders the persistent 3D hologram guide (centerline + 1:1 unbuilt block holograms & wireframes)
     * for an actively executing Survival path build so the player sees exactly where to walk
     * and watches blocks vanish 1-by-1 as they are placed.
     */
    private static void renderActiveBuildGuide(
            Minecraft client,
            LocalPlayer player,
            PaveletConfig config,
            BlockHitResult blockHitResult,
            List<TexturedGhostBlockRenderer.GhostBlockEntry> ghostEntries,
            List<TexturedGhostBlockRenderer.TintedBlockEntry> tintedEntries,
            Set<BlockPos> queuedPositions
    ) {
        ClientActiveBuildState activeBuild = ClientActiveBuildState.getInstance();
        if (!activeBuild.isActive()) {
            return;
        }
        PathPreset activePreset = PathPresetManager.getClientPreset(activeBuild.getPresetId());
        if (activePreset == null) {
            return;
        }

        PaveletConfig effectiveConfig = PaveletServerState.getEffectiveConfig();
        double reachDistance = effectiveConfig.survivalReachDistance > 0.0
                ? effectiveConfig.survivalReachDistance : REACH_DISTANCE;
        Vec3 cameraPos = ClientCompat.getCameraPosition(client);
        if (cameraPos == null) {
            return;
        }
        Vec3 playerPos = player.position();
        double maxDistSq = MAX_RENDER_DISTANCE * MAX_RENDER_DISTANCE;

        List<Point3d> samples = activeBuild.getOrComputeRenderSamples(SPLINE_STEP);
        int guideGold = ARGB.color(220, 255, 215, 0);
        for (int i = 0; i < samples.size() - 1; i++) {
            Point3d p1 = samples.get(i);
            Point3d p2 = samples.get(i + 1);
            if (cameraPos.distanceToSqr(p1.x(), p1.y(), p1.z()) > maxDistSq
                    && cameraPos.distanceToSqr(p2.x(), p2.y(), p2.z()) > maxDistSq) {
                continue;
            }
            double surfY1 = findSurfaceY(client.level, p1.x(), p1.z(), p1.y());
            double surfY2 = findSurfaceY(client.level, p2.x(), p2.z(), p2.y());
            Gizmos.line(new Vec3(p1.x(), surfY1, p1.z()), new Vec3(p2.x(), surfY2, p2.z()), guideGold, 2.5f);
        }

        Map<BlockPos, BlockState> plannedStates =
                activeBuild.getOrComputePlannedStates(client.level, activePreset);
        renderPlannedBlocks(
                client,
                config,
                plannedStates,
                cameraPos,
                playerPos,
                reachDistance,
                blockHitResult,
                2.2f,
                1.3f,
                180,
                ghostEntries,
                tintedEntries,
                queuedPositions
        );
    }

    private static void renderPlannedBlocks(
            Minecraft client,
            PaveletConfig config,
            Map<BlockPos, BlockState> plannedStates,
            Vec3 cameraPos,
            Vec3 playerPos,
            double reachDistance,
            BlockHitResult blockHitResult,
            float inReachStroke,
            float outOfReachStroke,
            int outOfReachAlpha,
            List<TexturedGhostBlockRenderer.GhostBlockEntry> ghostEntries,
            List<TexturedGhostBlockRenderer.TintedBlockEntry> tintedEntries,
            Set<BlockPos> queuedPositions
    ) {
        if (plannedStates == null || plannedStates.isEmpty()) {
            return;
        }
        String ghostStyle = PaveletConfig.normalizeGhostStyle(config.ghostBlockStyle);
        BlockPos hoveredBlockPos = BlueprintAutoPickHandler.resolvePlannedTargetPos(
                client.level, plannedStates, blockHitResult);

        for (Map.Entry<BlockPos, BlockState> entry : plannedStates.entrySet()) {
            BlockPos blockPos = entry.getKey();
            BlockState targetState = entry.getValue();
            if (!isWithinDistance(cameraPos, blockPos, MAX_RENDER_DISTANCE)) {
                continue;
            }
            BlockState currentState = client.level.getBlockState(blockPos);
            if (BlueprintProgressTracker.isBlockMatchingTarget(currentState, targetState)) {
                continue; // Already built - progressive vanish!
            }
            if (!queuedPositions.add(blockPos)) {
                continue; // Already rendered by active build guide
            }

            boolean inReach = isWithinDistance(playerPos, blockPos, reachDistance);
            boolean hovered = blockPos.equals(hoveredBlockPos);
            int wireColor = hovered
                    ? ARGB.color(255, 240, 255, 190)
                    : (inReach ? ARGB.color(255, 0, 255, 100) : ARGB.color(outOfReachAlpha, 0, 215, 255));
            float strokeWidth = (inReach ? inReachStroke : outOfReachStroke) + (hovered ? 1.2f : 0.0f);
            float effectiveOpacity = TexturedGhostBlockRenderer.computeEffectiveOpacity(config.ghostBlockOpacity, hovered);

            if (PaveletConfig.GHOST_STYLE_TEXTURED.equals(ghostStyle)) {
                ghostEntries.add(TexturedGhostBlockRenderer.createEntry(
                        client, blockPos, targetState, plannedStates, effectiveOpacity, hovered));
                Gizmos.cuboid(createExpandedWireBox(blockPos), GizmoStyle.stroke(wireColor, strokeWidth));
            } else if (PaveletConfig.GHOST_STYLE_TINTED.equals(ghostStyle)) {
                // Route tinted fill through entityTranslucent custom geometry (instead of GizmoStyle.strokeAndFill /
                // debugFilledBox) so Iris shaderpacks (BSL, Photon, etc.) render translucent fill reliably.
                if (!targetState.isAir()) {
                    int baseTint = getBlockTintColor(targetState);
                    tintedEntries.add(TexturedGhostBlockRenderer.createTintedEntry(
                            client, blockPos, baseTint, effectiveOpacity, plannedStates));
                }
                Gizmos.cuboid(createExpandedWireBox(blockPos), GizmoStyle.stroke(wireColor, strokeWidth));
            } else {
                Gizmos.cuboid(blockPos, GizmoStyle.stroke(wireColor, strokeWidth));
            }
        }
    }

    private static AABB createExpandedWireBox(BlockPos blockPos) {
        return new AABB(
                blockPos.getX() - 0.006,
                blockPos.getY(),
                blockPos.getZ() - 0.006,
                blockPos.getX() + 1.006,
                blockPos.getY() + 1.018,
                blockPos.getZ() + 1.006
        );
    }

    private static BlockHitResult resolveBlockHitResult(Minecraft client) {
        if (client != null && client.hitResult instanceof BlockHitResult blockHit
                && blockHit.getType() == HitResult.Type.BLOCK) {
            return blockHit;
        }
        return null;
    }

    private static double getCachedSufficientRatio(
            Minecraft client,
            LocalPlayer player,
            List<BlockPos> waypoints,
            int radius,
            PathPreset preset,
            PlayerPaveletData data,
            PaveletConfig effectiveConfig
    ) {
        long now = System.currentTimeMillis();
        int presetHash = preset != null ? preset.hashCode() : 0;
        int ruleFingerprint = Objects.hash(
                effectiveConfig.requireMaterialsInSurvival,
                effectiveConfig.consumeToolDurability,
                effectiveConfig.requireCorrectToolType,
                effectiveConfig.protectCoreZone,
                data.boundTool()
        );
        if (waypoints.size() == cachedRatioWaypoints
                && radius == cachedRatioRadius
                && presetHash == cachedRatioPresetHash
                && ruleFingerprint == cachedRatioRuleFingerprint
                && (now - cachedRatioTimestamp) < COST_CACHE_TTL_MS) {
            return cachedSufficientRatio;
        }
        cachedRatioWaypoints = waypoints.size();
        cachedRatioRadius = radius;
        cachedRatioPresetHash = presetHash;
        cachedRatioRuleFingerprint = ruleFingerprint;
        cachedRatioTimestamp = now;
        cachedSufficientRatio = MaterialCostEstimator.estimateWaypointCost(
                client.level, player.getInventory(), waypoints, radius, preset, false
        ).sufficientRatio();
        return cachedSufficientRatio;
    }

    public static int getBlockTintColor(BlockState targetState) {
        if (targetState == null) {
            return ARGB.color(60, 0, 210, 255);
        }
        var block = targetState.getBlock();
        if (block == Blocks.DIRT_PATH
                || block == Blocks.SAND
                || block == Blocks.SANDSTONE
                || block == Blocks.SMOOTH_SANDSTONE
                || block == Blocks.CUT_SANDSTONE
                || block == Blocks.PACKED_MUD) {
            return ARGB.color(80, 185, 145, 80);
        }
        if (block == Blocks.COBBLESTONE
                || block == Blocks.STONE
                || block == Blocks.STONE_BRICKS
                || block == Blocks.ANDESITE) {
            return ARGB.color(80, 130, 130, 135);
        }
        if (block == Blocks.MOSSY_COBBLESTONE
                || block == Blocks.MOSSY_STONE_BRICKS) {
            return ARGB.color(80, 115, 140, 105);
        }
        if (block == Blocks.GRAVEL) {
            return ARGB.color(80, 150, 140, 135);
        }
        if (block == Blocks.SNOW_BLOCK
                || block == Blocks.CALCITE
                || block == Blocks.DIORITE) {
            return ARGB.color(80, 220, 230, 240);
        }
        if (block == Blocks.COARSE_DIRT
                || block == Blocks.DIRT
                || block == Blocks.ROOTED_DIRT
                || block == Blocks.PODZOL
                || block == Blocks.MUD) {
            return ARGB.color(80, 130, 85, 45);
        }
        if (block == Blocks.BRICKS
                || block == Blocks.TERRACOTTA
                || block == Blocks.RED_SANDSTONE) {
            return ARGB.color(80, 175, 90, 65);
        }
        return ARGB.color(70, 0, 200, 255);
    }

    private static void drawDashedGhostLine(BlockPos from, BlockPos to) {
        Vec3 start = new Vec3(from.getX() + 0.5, from.getY() + 1.1, from.getZ() + 0.5);
        Vec3 end = new Vec3(to.getX() + 0.5, to.getY() + 1.1, to.getZ() + 0.5);
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        if (dist < 0.1) {
            return;
        }

        int steps = (int) (dist / 0.6);
        int color = ARGB.color(220, 0, 220, 255);
        for (int i = 0; i < steps; i += 2) {
            double t1 = (double) i / Math.max(1, steps);
            double t2 = (double) Math.min(steps, i + 1) / Math.max(1, steps);
            Vec3 p1 = start.add(delta.scale(t1));
            Vec3 p2 = start.add(delta.scale(t2));
            Gizmos.line(p1, p2, color, 2.0f);
        }
    }

    public static double findSurfaceY(Level level, double x, double z, double refY) {
        if (level == null) {
            return refY + 0.05;
        }
        int blockX = (int) Math.floor(x);
        int blockZ = (int) Math.floor(z);
        return findSurfaceBlockY(level, blockX, blockZ, (int) Math.floor(refY)) + 1.05;
    }

    public static int findSurfaceBlockY(Level level, int blockX, int blockZ, int refY) {
        if (level == null) {
            return refY;
        }
        int startY = Math.min(level.getMaxY(), refY + 5);
        int minY = Math.max(level.getMinY(), refY - 5);
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos(blockX, startY, blockZ);
        for (int y = startY; y >= minY; y--) {
            mpos.setY(y);
            var state = level.getBlockState(mpos);
            if (CommonCompat.blocksMotion(state, level, mpos)) {
                return y;
            }
        }
        return refY;
    }

    public static boolean isWithinDistance(Vec3 from, BlockPos to, double maxDistance) {
        if (from == null || to == null) {
            return false;
        }
        return from.distanceToSqr(Vec3.atCenterOf(to)) <= (maxDistance * maxDistance);
    }
}
