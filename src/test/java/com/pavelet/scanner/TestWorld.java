package com.pavelet.scanner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.Biome;
//? if <26.4 {
/*import net.minecraft.world.level.biome.BiomeManager;
*///?}
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTickAccess;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * In-memory mock LevelAccessor for GroundScanner and FoliageClearer unit tests.
 */
public class TestWorld implements LevelAccessor {

    private final Map<BlockPos, BlockState> blocks = new HashMap<>();

    public void setBlockState(BlockPos pos, BlockState state) {
        blocks.put(pos.immutable(), state);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        BlockState state = getBlockState(pos);
        if (state.is(Blocks.WATER)) {
            return Fluids.WATER.defaultFluidState();
        }
        if (state.is(Blocks.LAVA)) {
            return Fluids.LAVA.defaultFluidState();
        }
        return Fluids.EMPTY.defaultFluidState();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
        blocks.put(pos.immutable(), state);
        return true;
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drop, Entity breakingEntity, int maxUpdateDepth) {
        blocks.put(pos.immutable(), Blocks.AIR.defaultBlockState());
        return true;
    }

    @Override
    public int getHeight(Heightmap.Types heightmapType, int x, int z) {
        int max = getMinY();
        for (BlockPos pos : blocks.keySet()) {
            if (pos.getX() == x && pos.getZ() == z && !getBlockState(pos).isAir()) {
                if (pos.getY() + 1 > max) {
                    max = pos.getY() + 1;
                }
            }
        }
        return max;
    }

    @Override
    public int getMinY() {
        return -64;
    }

    @Override
    public int getHeight() {
        return 384;
    }

    @Override public long nextSubTickCount() { return 0; }
    @Override public LevelTickAccess<Block> getBlockTicks() { return null; }
    @Override public LevelTickAccess<Fluid> getFluidTicks() { return null; }
    @Override public MinecraftServer getServer() { return null; }
    @Override public LevelData getLevelData() { return null; }
    @Override public ChunkSource getChunkSource() { return null; }
    @Override public RandomSource getRandom() { return null; }
    @Override public void playSound(Entity player, BlockPos pos, SoundEvent sound, SoundSource category, float volume, float pitch) {}
    @Override public void addParticle(ParticleOptions particleData, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {}
    @Override public void levelEvent(Entity entity, int type, BlockPos pos, int data) {}
    @Override public void gameEvent(Holder<GameEvent> gameEvent, Vec3 position, GameEvent.Context context) {}
    @Override public List<Entity> getEntities(Entity except, AABB box, Predicate<? super Entity> predicate) { return List.of(); }
    @Override public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> filter, AABB box, Predicate<? super T> predicate) { return List.of(); }
    @Override public List<? extends Player> players() { return List.of(); }
    @Override public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus targetStatus, boolean create) { return null; }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public Holder<Biome> getBiome(BlockPos pos) { return null; }
    //? if >=26.4 {
    @Override public Holder<Biome> getUncachedBiome(int quartX, int quartY, int quartZ) { return null; }
    //?} else {
    /*@Override public Holder<Biome> getUncachedNoiseBiome(int quartX, int quartY, int quartZ) { return null; }
    @Override public BiomeManager getBiomeManager() { return null; }
    *///?}
    @Override public boolean isClientSide() { return false; }
    @Override public int getSeaLevel() { return 63; }
    @Override public DimensionType dimensionType() { return null; }
    @Override public RegistryAccess registryAccess() { return null; }
    @Override public FeatureFlagSet enabledFeatures() { return FeatureFlagSet.of(); }
    @Override public WorldBorder getWorldBorder() { return null; }
    @Override public int getSkyDarken() { return 0; }
    @Override public EnvironmentAttributeReader environmentAttributes() { return null; }
    @Override public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> predicate) { return predicate.test(getFluidState(pos)); }
    @Override public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> predicate) { return predicate.test(getBlockState(pos)); }
    @Override public boolean removeBlock(BlockPos pos, boolean isMoving) { blocks.remove(pos); return true; }
    @Override public LevelLightEngine getLightEngine() { return null; }
}
