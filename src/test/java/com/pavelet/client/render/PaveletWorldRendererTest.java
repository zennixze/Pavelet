package com.pavelet.client.render;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PaveletWorldRendererTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @DisplayName("isWithinDistanceCulling correctly filters blocks beyond max distance")
    void testDistanceCulling() {
        Vec3 camera = new Vec3(0, 64, 0);
        BlockPos nearPos = new BlockPos(10, 64, 10); // dist ~14.1
        BlockPos farPos = new BlockPos(100, 64, 0);   // dist 100

        assertThat(PaveletWorldRenderer.isWithinDistance(camera, nearPos, 48.0)).isTrue();
        assertThat(PaveletWorldRenderer.isWithinDistance(camera, farPos, 48.0)).isFalse();
    }

    @Test
    @DisplayName("isActiveReach correctly identifies blocks within player reach distance")
    void testActiveReach() {
        Vec3 playerPos = new Vec3(0, 64, 0);
        BlockPos withinReach = new BlockPos(2, 64, 2); // dist ~2.82 <= 4.5
        BlockPos outsideReach = new BlockPos(5, 64, 0); // dist 5.0 > 4.5

        assertThat(PaveletWorldRenderer.isWithinDistance(playerPos, withinReach, 4.5)).isTrue();
        assertThat(PaveletWorldRenderer.isWithinDistance(playerPos, outsideReach, 4.5)).isFalse();
    }

    @Test
    @DisplayName("Exposed face culling emits only UP on flat ground/interior and includes air-facing slope sides")
    void testExposedFaceCulling() {
        BlockPos center = new BlockPos(10, 64, 10);

        // Flat road surrounded on all 4 horizontal sides by solid ground or neighboring planned blocks
        int flatMask = TexturedGhostBlockRenderer.computeExposedFaceMask(center, neighbor -> true);
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.UP)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.DOWN)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.NORTH)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.SOUTH)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.EAST)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(flatMask, Direction.WEST)).isFalse();

        // Slope/ledge edge: SOUTH and WEST have adjacent road/terrain, NORTH and EAST open to air
        Set<BlockPos> solidOrPlanned = Set.of(center.south(), center.west());
        int ledgeMask = TexturedGhostBlockRenderer.computeExposedFaceMask(center, solidOrPlanned::contains);
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(ledgeMask, Direction.UP)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(ledgeMask, Direction.NORTH)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(ledgeMask, Direction.EAST)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(ledgeMask, Direction.SOUTH)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isFaceExposed(ledgeMask, Direction.WEST)).isFalse();
    }

    @Test
    @DisplayName("Surface lift aligns full blocks and shorter blocks (Dirt Path 15/16, Slabs) cleanly above ground")
    void testSurfaceLiftForFullAndShortBlocks() {
        // Full block (1.0): top renders at 1.0 + 0.015 = 1.015
        float fullLift = TexturedGhostBlockRenderer.computeSurfaceLiftY(1.0f);
        assertThat(fullLift).isCloseTo(0.015f, within(1e-5f));
        assertThat(1.0f + fullLift).isCloseTo(1.015f, within(1e-5f));

        // Dirt Path (15/16 = 0.9375): lifted by 0.0625 + 0.015 = 0.0775 so top sits flush at 1.015
        float dirtPathLift = TexturedGhostBlockRenderer.computeSurfaceLiftY(0.9375f);
        assertThat(dirtPathLift).isCloseTo(0.0775f, within(1e-5f));
        assertThat(0.9375f + dirtPathLift).isCloseTo(1.015f, within(1e-5f));

        // Bottom slab (8/16 = 0.5): lifted by 0.515 so top sits flush at 1.015
        float slabLift = TexturedGhostBlockRenderer.computeSurfaceLiftY(0.5f);
        assertThat(slabLift).isCloseTo(0.515f, within(1e-5f));
        assertThat(0.5f + slabLift).isCloseTo(1.015f, within(1e-5f));

        // Invalid NaN falls back safely
        assertThat(TexturedGhostBlockRenderer.computeSurfaceLiftY(Float.NaN)).isCloseTo(0.015f, within(1e-5f));
    }

    @Test
    @DisplayName("Effective opacity clamps range and applies capped hover boost")
    void testEffectiveOpacityAndHoverBoost() {
        assertThat(TexturedGhostBlockRenderer.computeEffectiveOpacity(0.55f, false))
                .isCloseTo(0.55f, within(1e-5f));
        assertThat(TexturedGhostBlockRenderer.computeEffectiveOpacity(0.55f, true))
                .isCloseTo(0.65f, within(1e-5f));
        assertThat(TexturedGhostBlockRenderer.computeEffectiveOpacity(0.85f, true))
                .isCloseTo(0.90f, within(1e-5f));
        assertThat(TexturedGhostBlockRenderer.computeEffectiveOpacity(0.05f, false))
                .isCloseTo(0.20f, within(1e-5f));
    }

    @Test
    @DisplayName("Light emission boosts block light without erasing sky light")
    void testApplyLightEmission() {
        int outdoorDay = (15 << 20) | (4 << 4);
        int emissiveGlowstone = TexturedGhostBlockRenderer.applyLightEmission(outdoorDay, 15);
        assertThat((emissiveGlowstone >> 20) & 0xF).isEqualTo(15);
        assertThat((emissiveGlowstone >> 4) & 0xF).isEqualTo(15);

        int unchanged = TexturedGhostBlockRenderer.applyLightEmission(outdoorDay, 0);
        assertThat(unchanged).isEqualTo(outdoorDay);
    }

    @Test
    @DisplayName("Front-face side culling keeps only camera-facing exposed horizontal sides")
    void testSideFacingCameraCulling() {
        // Block at (10, 64, 10); camera due SOUTH at (10.5, 66, 15.0) -> dx = -0.5, dz = -5.0
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.SOUTH, -0.5f, -5.0f)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.NORTH, -0.5f, -5.0f)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.EAST, -0.5f, -5.0f)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.WEST, -0.5f, -5.0f)).isFalse();

        // Camera diagonally SOUTHEAST at (14.0, 66, 15.0) -> dx = -4.0, dz = -5.0
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.SOUTH, -4.0f, -5.0f)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.EAST, -4.0f, -5.0f)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.NORTH, -4.0f, -5.0f)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.WEST, -4.0f, -5.0f)).isFalse();

        // Camera diagonally NORTHWEST at (6.0, 66, 5.0) -> dx = +4.0, dz = +5.0
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.NORTH, 4.0f, 5.0f)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.WEST, 4.0f, 5.0f)).isTrue();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.SOUTH, 4.0f, 5.0f)).isFalse();
        assertThat(TexturedGhostBlockRenderer.isSideFacingCamera(Direction.EAST, 4.0f, 5.0f)).isFalse();
    }

    @Test
    @DisplayName("Shader-safe Tinted ghost mode computes clamped translucent alpha and bundles opaque white texture")
    void testTintedAlphaAndBundledWhiteTexture() throws Exception {
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(0.20f)).isBetween(35, 45);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(0.55f)).isBetween(100, 110);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(0.85f)).isBetween(158, 168);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(0.90f)).isBetween(168, 178);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(Float.NaN)).isBetween(100, 110);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(0.0f)).isGreaterThanOrEqualTo(35);
        assertThat(TexturedGhostBlockRenderer.computeTintedAlpha(5.0f)).isLessThanOrEqualTo(220);

        assertThat(TexturedGhostBlockRenderer.TINTED_WHITE_TEXTURE.toString())
                .isEqualTo("pavelet:textures/misc/white.png");
        try (var stream = TexturedGhostBlockRenderer.class.getResourceAsStream("/assets/pavelet/textures/misc/white.png")) {
            assertThat(stream).as("Bundled 4x4 white.png texture for shader-safe Tinted rendering").isNotNull();
            byte[] bytes = stream.readAllBytes();
            assertThat(bytes.length).isGreaterThan(32);
            // Verify PNG signature bytes
            assertThat(bytes[0]).isEqualTo((byte) 0x89);
            assertThat(bytes[1]).isEqualTo((byte) 'P');
            assertThat(bytes[2]).isEqualTo((byte) 'N');
            assertThat(bytes[3]).isEqualTo((byte) 'G');
        }
    }

    @Test
    @DisplayName("getBlockTintColor assigns themed tints (not default cyan fallback) to every built-in preset block")
    void testGetBlockTintColorCoversAllBuiltinPresetBlocks() {
        int fallbackCyan = ARGB.color(70, 0, 200, 255);
        List<Block> builtinBlocks = List.of(
                Blocks.DIRT_PATH, Blocks.COARSE_DIRT, Blocks.GRAVEL, Blocks.COBBLESTONE, Blocks.ROOTED_DIRT,
                Blocks.STONE_BRICKS, Blocks.ANDESITE, Blocks.MOSSY_COBBLESTONE,
                Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SANDSTONE, Blocks.PACKED_MUD, Blocks.SAND,
                Blocks.PODZOL, Blocks.DIORITE, Blocks.CALCITE, Blocks.SNOW_BLOCK
        );
        for (Block block : builtinBlocks) {
            assertThat(PaveletWorldRenderer.getBlockTintColor(block.defaultBlockState()))
                    .as("Built-in block %s must have a dedicated tint color instead of cyan fallback", block)
                    .isNotEqualTo(fallbackCyan);
        }
    }
}
