package com.pavelet.scanner;

import com.pavelet.core.scanner.GroundScanner;
import com.pavelet.core.scanner.ScanResult;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroundScannerTest {

    private static PathPreset soilPreset;
    private static PathPreset sandPreset;

    private static PathPreset createPreset(String replaceableTag, String paletteBlock) {
        Identifier blockId = Identifier.fromNamespaceAndPath("minecraft", paletteBlock);
        return new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", "test"), 1, "Test", "preset.pavelet.test",
                123L, 3, 0.15, 0.40, replaceableTag, blockId,
                true, true, List.of(new PaletteEntry(blockId, 100.0))
        );
    }

    private static PathPreset createPreset(String replaceableTag) {
        return createPreset(replaceableTag, "dirt");
    }

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        soilPreset = PathPresetManager.getPreset(Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"));
        sandPreset = createPreset("#c:sands");
    }

    @Test
    @DisplayName("scanColumn finds flat soil ground at reference elevation")
    void testScanFlatGround() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(0, 64, 0);

        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(groundPos.above(1), Blocks.AIR.defaultBlockState());
        world.setBlockState(groundPos.above(2), Blocks.AIR.defaultBlockState());

        ScanResult result = GroundScanner.scanColumn(world, 0, 0, 64, soilPreset);

        assertThat(result.isValid()).isTrue();
        assertThat(result.targetGroundPos()).isEqualTo(groundPos);
        assertThat(result.isSteepSlope()).isFalse();
        assertThat(result.foliagePositionsToClear()).isEmpty();
    }

    @Test
    @DisplayName("scanColumn classifies Delta Y <= 1 as natural slope (not steep)")
    void testScanNaturalSlope() {
        TestWorld world = new TestWorld();

        // 1 block up
        BlockPos slopeUpPos = new BlockPos(1, 65, 0);
        world.setBlockState(slopeUpPos, Blocks.DIRT.defaultBlockState());
        ScanResult resultUp = GroundScanner.scanColumn(world, 1, 0, 64, soilPreset);
        assertThat(resultUp.isValid()).isTrue();
        assertThat(resultUp.targetGroundPos()).isEqualTo(slopeUpPos);
        assertThat(resultUp.isSteepSlope()).isFalse();

        // 1 block down
        BlockPos slopeDownPos = new BlockPos(2, 63, 0);
        world.setBlockState(slopeDownPos, Blocks.DIRT.defaultBlockState());
        ScanResult resultDown = GroundScanner.scanColumn(world, 2, 0, 64, soilPreset);
        assertThat(resultDown.isValid()).isTrue();
        assertThat(resultDown.targetGroundPos()).isEqualTo(slopeDownPos);
        assertThat(resultDown.isSteepSlope()).isFalse();
    }

    @Test
    @DisplayName("scanColumn classifies Delta Y >= 2 as steep slope")
    void testScanSteepSlope() {
        TestWorld world = new TestWorld();

        // 2 blocks up
        BlockPos steepUpPos = new BlockPos(1, 66, 0);
        world.setBlockState(steepUpPos, Blocks.DIRT.defaultBlockState());
        ScanResult resultUp = GroundScanner.scanColumn(world, 1, 0, 64, soilPreset);
        assertThat(resultUp.isValid()).isTrue();
        assertThat(resultUp.targetGroundPos()).isEqualTo(steepUpPos);
        assertThat(resultUp.isSteepSlope()).isTrue();

        // 3 blocks down
        BlockPos steepDownPos = new BlockPos(2, 61, 0);
        world.setBlockState(steepDownPos, Blocks.DIRT.defaultBlockState());
        ScanResult resultDown = GroundScanner.scanColumn(world, 2, 0, 64, soilPreset);
        assertThat(resultDown.isValid()).isTrue();
        assertThat(resultDown.targetGroundPos()).isEqualTo(steepDownPos);
        assertThat(resultDown.isSteepSlope()).isTrue();
    }

    @Test
    @DisplayName("scanColumn penetrates leaves and foliage while collecting foliage to clear")
    void testScanPenetratesLeavesAndFoliage() {
        TestWorld world = new TestWorld();
        BlockPos groundPos = new BlockPos(5, 64, 5);

        world.setBlockState(new BlockPos(5, 68, 5), Blocks.OAK_LEAVES.defaultBlockState());
        world.setBlockState(new BlockPos(5, 67, 5), Blocks.AIR.defaultBlockState());
        world.setBlockState(new BlockPos(5, 66, 5), Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        world.setBlockState(new BlockPos(5, 65, 5), Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        world.setBlockState(groundPos, Blocks.GRASS_BLOCK.defaultBlockState());

        ScanResult result = GroundScanner.scanColumn(world, 5, 5, 64, soilPreset);

        assertThat(result.isValid()).isTrue();
        assertThat(result.targetGroundPos()).isEqualTo(groundPos);
        assertThat(result.foliagePositionsToClear()).containsExactlyInAnyOrder(new BlockPos(5, 65, 5), new BlockPos(5, 66, 5));
    }

    @Test
    @DisplayName("scanColumn rejects columns hitting unreplaceable solid or liquid blocks")
    void testScanUnreplaceableRejection() {
        TestWorld world = new TestWorld();
        List<net.minecraft.world.level.block.Block> unreplaceable = List.of(
                Blocks.WATER, Blocks.BEDROCK, Blocks.OAK_PLANKS, Blocks.DIAMOND_ORE
        );
        for (int i = 0; i < unreplaceable.size(); i++) {
            BlockPos pos = new BlockPos(10 + i, 64, 10);
            world.setBlockState(pos, unreplaceable.get(i).defaultBlockState());
            ScanResult result = GroundScanner.scanColumn(world, pos.getX(), pos.getZ(), 64, soilPreset);
            assertThat(result.isValid()).isFalse();
        }
    }

    @Test
    @DisplayName("scanColumn seamlessly scans and matches all natural terrain (stone, andesite, dirt, sand, gravel)")
    void testScanAllNaturalTerrains() {
        TestWorld world = new TestWorld();
        List<BlockPos> positions = List.of(
                new BlockPos(30, 64, 30), new BlockPos(31, 64, 30), new BlockPos(32, 64, 30),
                new BlockPos(33, 64, 30), new BlockPos(34, 64, 30), new BlockPos(35, 64, 30),
                new BlockPos(36, 64, 30), new BlockPos(37, 64, 30), new BlockPos(38, 64, 30)
        );
        List<net.minecraft.world.level.block.Block> blocks = List.of(
                Blocks.STONE, Blocks.ANDESITE, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.GRAVEL,
                Blocks.NETHERRACK, Blocks.END_STONE, Blocks.PACKED_ICE, Blocks.SCULK
        );
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            world.setBlockState(pos, blocks.get(i).defaultBlockState());
            ScanResult result = GroundScanner.scanColumn(world, pos.getX(), pos.getZ(), 64, soilPreset);
            assertThat(result.isValid()).isTrue();
            assertThat(result.targetGroundPos()).isEqualTo(pos);
        }
    }

    @Test
    @DisplayName("scanColumn rejects when exceeding maximum scan depth without ground")
    void testScanExceedingMaxDepth() {
        TestWorld world = new TestWorld();
        // Column is entirely air
        ScanResult result = GroundScanner.scanColumn(world, 50, 50, 64, soilPreset);
        assertThat(result.isValid()).isFalse();
    }

    @Test
    @DisplayName("scanColumn successfully detects ground under bridge and inside caves without being blocked by ceiling")
    void testScanUnderBridgeAndInCave() {
        TestWorld world = new TestWorld();

        // 1. Under a wooden bridge (Ground at Y=64, Air at Y=65..69, Bridge at Y=70, Air above)
        BlockPos groundUnderBridge = new BlockPos(100, 64, 100);
        world.setBlockState(groundUnderBridge, Blocks.GRASS_BLOCK.defaultBlockState());
        world.setBlockState(new BlockPos(100, 70, 100), Blocks.OAK_PLANKS.defaultBlockState());
        world.setBlockState(new BlockPos(100, 71, 100), Blocks.AIR.defaultBlockState());

        ScanResult bridgeResult = GroundScanner.scanColumn(world, 100, 100, 64, soilPreset);
        assertThat(bridgeResult.isValid()).isTrue();
        assertThat(bridgeResult.targetGroundPos()).isEqualTo(groundUnderBridge);

        // 2. Inside a cave / tunnel (Floor at Y=40, Air at Y=41..46, Roof at Y=47, Mountain rock at Y=48..90)
        BlockPos caveFloor = new BlockPos(200, 40, 200);
        world.setBlockState(caveFloor, Blocks.DEEPSLATE.defaultBlockState());
        world.setBlockState(new BlockPos(200, 47, 200), Blocks.STONE.defaultBlockState());
        world.setBlockState(new BlockPos(200, 75, 200), Blocks.GRASS_BLOCK.defaultBlockState());

        ScanResult caveResult = GroundScanner.scanColumn(world, 200, 200, 40, soilPreset);
        assertThat(caveResult.isValid()).isTrue();
        assertThat(caveResult.targetGroundPos()).isEqualTo(caveFloor);
    }

    @Test
    @DisplayName("isMatchPreset correctly matches replaceable tags, single blocks, and rejects mismatches")
    void testIsMatchPresetTagMatching() {
        PathPreset icePreset = createPreset("#minecraft:ice", "ice");
        PathPreset sandTagPreset = createPreset("#c:sands", "sand");
        PathPreset soilsPreset = createPreset("#c:soils", "dirt");
        PathPreset whitelistedSoilsPreset = createPreset("#pavelet:whitelisted_soils", "dirt");
        PathPreset naturalTerrainsPreset = createPreset("#pavelet:natural_terrains", "dirt");
        PathPreset singleBlockPreset = createPreset("minecraft:sand", "sand");
        PathPreset invalidBlockPreset = createPreset("minecraft:invalid_block", "dirt");
        PathPreset unrecognizedTagPreset = createPreset("#custom:unknown_tag", "glass");
        PathPreset nullTagPreset = createPreset(null, "dirt");

        // #minecraft:ice does not match stone or grass
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), icePreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.GRASS_BLOCK.defaultBlockState(), icePreset)).isFalse();

        // #c:sands matches sand but rejects stone
        assertThat(GroundScanner.isMatchPreset(Blocks.SAND.defaultBlockState(), sandTagPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), sandTagPreset)).isFalse();

        // #c:soils and #pavelet:whitelisted_soils match dirt/grass but reject stone
        assertThat(GroundScanner.isMatchPreset(Blocks.DIRT.defaultBlockState(), soilsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.GRASS_BLOCK.defaultBlockState(), soilsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), soilsPreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.DIRT.defaultBlockState(), whitelistedSoilsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.GRASS_BLOCK.defaultBlockState(), whitelistedSoilsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), whitelistedSoilsPreset)).isFalse();

        // natural_terrains and null match natural ground
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), naturalTerrainsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.DIRT.defaultBlockState(), naturalTerrainsPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), nullTagPreset)).isTrue();

        // Single block ID matching
        assertThat(GroundScanner.isMatchPreset(Blocks.SAND.defaultBlockState(), singleBlockPreset)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.DIRT.defaultBlockState(), singleBlockPreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.SAND.defaultBlockState(), invalidBlockPreset)).isFalse();

        // Unrecognized tag returns false
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), unrecognizedTagPreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.DIRT.defaultBlockState(), unrecognizedTagPreset)).isFalse();
    }

    @Test
    @DisplayName("Single-block replaceable_tag still refuses ores and protected structures")
    void testSingleBlockReplaceableTagRespectsSafetyGates() {
        PathPreset orePreset = createPreset("minecraft:diamond_ore", "dirt");
        PathPreset chestPreset = createPreset("minecraft:chest", "dirt");
        PathPreset planksPreset = createPreset("minecraft:oak_planks", "dirt");
        PathPreset farmlandPreset = createPreset("minecraft:farmland", "dirt");

        assertThat(GroundScanner.isMatchPreset(Blocks.DIAMOND_ORE.defaultBlockState(), orePreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.CHEST.defaultBlockState(), chestPreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.OAK_PLANKS.defaultBlockState(), planksPreset)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.FARMLAND.defaultBlockState(), farmlandPreset)).isFalse();
    }

    @Test
    @DisplayName("Natural terrain and stone/soil helpers exclude crafted building blocks and farmland")
    void testNaturalTerrainExcludesCraftedBlocksAndFarmland() {
        assertThat(GroundScanner.isProtectedStructure(Blocks.FARMLAND.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isSoil(Blocks.FARMLAND.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isStone(Blocks.COBBLESTONE.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isStone(Blocks.COBBLED_DEEPSLATE.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isStone(Blocks.STONE_BRICKS.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isStone(Blocks.SMOOTH_STONE.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isNaturalGround(Blocks.FARMLAND.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isNaturalGround(Blocks.STONE_BRICKS.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isNaturalGround(Blocks.SMOOTH_SANDSTONE.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isNaturalGround(Blocks.CUT_SANDSTONE.defaultBlockState())).isFalse();
        assertThat(GroundScanner.isNaturalGround(Blocks.GLOWSTONE.defaultBlockState())).isFalse();

        // Uncut natural blocks remain matched
        assertThat(GroundScanner.isNaturalGround(Blocks.STONE.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isNaturalGround(Blocks.DEEPSLATE.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isNaturalGround(Blocks.SANDSTONE.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isNaturalGround(Blocks.GRASS_BLOCK.defaultBlockState())).isTrue();
    }

    @Test
    @DisplayName("Strict terrain mode (allowPaletteBlockMatch=false) protects non-terrain building blocks even if listed in palette")
    void testStrictTerrainModeProtectsNonTerrainPaletteBlocks() {
        PathPreset brickPersonalPreset = createPreset("#pavelet:natural_terrains", "deepslate_bricks");

        // Normal/server presets allow repainting existing palette blocks
        assertThat(GroundScanner.isMatchPreset(Blocks.DEEPSLATE_BRICKS.defaultBlockState(), brickPersonalPreset, true)).isTrue();

        // Strict terrain mode for remote personal presets rejects non-terrain building blocks while still matching terrain
        assertThat(GroundScanner.isMatchPreset(Blocks.DEEPSLATE_BRICKS.defaultBlockState(), brickPersonalPreset, false)).isFalse();
        assertThat(GroundScanner.isMatchPreset(Blocks.GRASS_BLOCK.defaultBlockState(), brickPersonalPreset, false)).isTrue();
        assertThat(GroundScanner.isMatchPreset(Blocks.STONE.defaultBlockState(), brickPersonalPreset, false)).isTrue();

        TestWorld world = new TestWorld();
        BlockPos castleFloor = new BlockPos(12, 64, 12);
        BlockPos grassPatch = new BlockPos(13, 64, 12);
        world.setBlockState(castleFloor, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        world.setBlockState(grassPatch, Blocks.GRASS_BLOCK.defaultBlockState());

        assertThat(GroundScanner.scanColumn(world, 12, 12, 64, brickPersonalPreset, false).isValid()).isFalse();
        assertThat(GroundScanner.scanColumn(world, 13, 12, 64, brickPersonalPreset, false).isValid()).isTrue();
    }

    @Test
    @DisplayName("isDescendable penetrates thin snow layers and powder snow but treats solid snow_block as solid")
    void testSnowLayerVsSolidSnowBlockDescendable() {
        assertThat(GroundScanner.isDescendable(Blocks.SNOW.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isDescendable(Blocks.POWDER_SNOW.defaultBlockState())).isTrue();
        assertThat(GroundScanner.isDescendable(Blocks.SNOW_BLOCK.defaultBlockState())).isFalse();
    }
}
