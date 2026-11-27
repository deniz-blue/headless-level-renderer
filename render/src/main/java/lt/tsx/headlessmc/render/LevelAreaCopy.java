package lt.tsx.headlessmc.render;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

public final class LevelAreaCopy implements BlockAndTintGetter, BiomeManager.NoiseBiomeSource {
    public static final int CHUNK_RADIUS = SectionMeshes.DISTANCE_IN_CHUNKS + 1;
    private static final int CHUNKS_ACROSS = CHUNK_RADIUS * 2 + 1;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int FULL_LIGHT = 15;

    private final int westChunkX;
    private final int northChunkZ;
    private final int minSection;
    private final int sectionCount;
    private final int lightSectionCount;
    private final int minBuildHeight;
    private final int height;
    private final boolean hasSkyLight;
    private final LevelLighting lighting;
    private final Holder<Biome> biomeOutsideCopy;
    private final BiomeManager biomeManager;
    private final PalettedContainer<BlockState>[] blocks;
    private final PalettedContainerRO<Holder<Biome>>[] biomes;
    private final DataLayer[] skyLight;
    private final DataLayer[] blockLight;

    @SuppressWarnings("unchecked")
    private LevelAreaCopy(Level level, BlockPos camera, LevelLighting lighting) {
        ChunkPos center = new ChunkPos(camera);
        this.westChunkX = center.x - CHUNK_RADIUS;
        this.northChunkZ = center.z - CHUNK_RADIUS;
        this.minSection = level.getMinSection();
        this.sectionCount = level.getSectionsCount();
        this.lightSectionCount = sectionCount + 2;
        this.minBuildHeight = level.getMinBuildHeight();
        this.height = level.getHeight();
        this.hasSkyLight = level.dimensionType().hasSkyLight();
        this.lighting = lighting;
        this.biomeOutsideCopy = level.getBiome(camera);
        this.biomeManager = level.getBiomeManager().withDifferentSource(this);
        this.blocks = new PalettedContainer[CHUNKS_ACROSS * CHUNKS_ACROSS * sectionCount];
        this.biomes = new PalettedContainerRO[CHUNKS_ACROSS * CHUNKS_ACROSS * sectionCount];
        this.skyLight = new DataLayer[CHUNKS_ACROSS * CHUNKS_ACROSS * lightSectionCount];
        this.blockLight = new DataLayer[CHUNKS_ACROSS * CHUNKS_ACROSS * lightSectionCount];
    }

    public static LevelAreaCopy of(Level level, BlockPos camera, LevelLighting lighting) {
        LevelAreaCopy copy = new LevelAreaCopy(level, camera, lighting);
        LevelLightEngine light = level.getLightEngine();
        LayerLightEventListener sky = light.getLayerListener(LightLayer.SKY);
        LayerLightEventListener block = light.getLayerListener(LightLayer.BLOCK);
        for (int x = 0; x < CHUNKS_ACROSS; x++) {
            for (int z = 0; z < CHUNKS_ACROSS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(copy.westChunkX + x, copy.northChunkZ + z);
                if (chunk != null) copy.copyChunk(chunk, x * CHUNKS_ACROSS + z, sky, block);
            }
        }
        return copy;
    }

    private void copyChunk(LevelChunk chunk, int column, LayerLightEventListener sky, LayerLightEventListener block) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int y = 0; y < sectionCount; y++) {
            LevelChunkSection section = sections[y];
            if (!section.hasOnlyAir()) blocks[column * sectionCount + y] = section.getStates().copy();
            // LevelChunkSection swaps in a new biome container instead of writing into the one it has, so holding it is a snapshot.
            biomes[column * sectionCount + y] = section.getBiomes();
        }
        for (int y = 0; y < lightSectionCount; y++) {
            SectionPos pos = SectionPos.of(chunk.getPos(), minSection - 1 + y);
            skyLight[column * lightSectionCount + y] = copyOf(sky.getDataLayerData(pos));
            blockLight[column * lightSectionCount + y] = copyOf(block.getDataLayerData(pos));
        }
    }

    private static @Nullable DataLayer copyOf(@Nullable DataLayer layer) {
        return layer == null ? null : layer.copy();
    }

    public LevelLighting lighting() {
        return lighting;
    }

    private int column(int chunkX, int chunkZ) {
        int x = chunkX - westChunkX;
        int z = chunkZ - northChunkZ;
        if (x < 0 || x >= CHUNKS_ACROSS || z < 0 || z >= CHUNKS_ACROSS) return -1;
        return x * CHUNKS_ACROSS + z;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int column = column(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        int section = SectionPos.blockToSectionCoord(pos.getY()) - minSection;
        if (column < 0 || section < 0 || section >= sectionCount) return AIR;
        PalettedContainer<BlockState> states = blocks[column * sectionCount + section];
        return states == null ? AIR : states.get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return layer == LightLayer.SKY ? skyLight(pos) : blockLight(pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return Math.max(blockLight(pos), skyLight(pos) - darkening);
    }

    private int blockLight(BlockPos pos) {
        int column = column(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        int section = SectionPos.blockToSectionCoord(pos.getY()) - minSection + 1;
        if (column < 0 || section < 0 || section >= lightSectionCount) return 0;
        DataLayer layer = blockLight[column * lightSectionCount + section];
        return layer == null ? 0 : layer.get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    // SkyLightSectionStorage: a section with no light data takes the bottom row of the nearest section above that has some, else full light.
    private int skyLight(BlockPos pos) {
        if (!hasSkyLight) return 0;
        int column = column(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        int section = SectionPos.blockToSectionCoord(pos.getY()) - minSection + 1;
        if (column < 0 || section >= lightSectionCount) return FULL_LIGHT;
        if (section < 0) return 0;
        DataLayer layer = skyLight[column * lightSectionCount + section];
        if (layer != null) return layer.get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        for (int above = section + 1; above < lightSectionCount; above++) {
            layer = skyLight[column * lightSectionCount + above];
            if (layer != null) return layer.get(pos.getX() & 15, 0, pos.getZ() & 15);
        }
        return FULL_LIGHT;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        throw new UnsupportedOperationException("a level copy keeps light values, not a light engine");
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return lighting.shade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        return lighting.shade(normalX, normalY, normalZ, shade);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(biomeManager.getBiome(pos).value(), pos.getX(), pos.getZ());
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        int column = column(QuartPos.toSection(quartX), QuartPos.toSection(quartZ));
        int clampedY = Mth.clamp(quartY, QuartPos.fromSection(minSection), QuartPos.fromSection(minSection + sectionCount) - 1);
        if (column < 0) return biomeOutsideCopy;
        PalettedContainerRO<Holder<Biome>> section = biomes[column * sectionCount + QuartPos.toSection(clampedY) - minSection];
        return section == null ? biomeOutsideCopy : section.get(quartX & 3, clampedY & 3, quartZ & 3);
    }

    @Override
    public int getMinBuildHeight() {
        return minBuildHeight;
    }

    @Override
    public int getHeight() {
        return height;
    }
}
