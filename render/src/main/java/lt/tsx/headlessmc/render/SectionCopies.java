package lt.tsx.headlessmc.render;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockAndTintGetter;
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
import org.joml.Vector3fc;

public final class SectionCopies implements BlockAndTintGetter, BiomeManager.NoiseBiomeSource {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int FULL_LIGHT = 15;

    record SectionCopy(
        @Nullable PalettedContainer<BlockState> blocks,
        PalettedContainerRO<Holder<Biome>> biomes,
        @Nullable DataLayer blockLight,
        @Nullable DataLayer skyLight,
        boolean skyLightFromSectionAbove
    ) {
        boolean isAir() {
            return blocks == null;
        }
    }

    private final Map<Long, SectionCopy> sections = new ConcurrentHashMap<>();
    private final int minSection;
    private final int maxSection;
    private final int minBuildHeight;
    private final int height;
    private final boolean hasSkyLight;
    private final FaceShading shading;
    private final BiomeManager biomeManager;
    private final Holder<Biome> biomeOutsideCopies;

    SectionCopies(Level level, BlockPos camera) {
        this.minSection = level.getMinSection();
        this.maxSection = level.getMaxSection();
        this.minBuildHeight = level.getMinBuildHeight();
        this.height = level.getHeight();
        this.hasSkyLight = level.dimensionType().hasSkyLight();
        this.shading = FaceShading.of(level);
        this.biomeManager = level.getBiomeManager().withDifferentSource(this);
        this.biomeOutsideCopies = level.getBiome(camera);
    }

    int minSection() {
        return minSection;
    }

    int maxSection() {
        return maxSection;
    }

    void copyColumn(LevelLightEngine light, LevelChunk chunk) {
        for (int y = minSection; y < maxSection; y++) copySection(light, chunk, y);
    }

    void copySection(LevelLightEngine light, LevelChunk chunk, int sectionY) {
        LevelChunkSection section = chunk.getSections()[sectionY - minSection];
        SectionPos pos = SectionPos.of(chunk.getPos(), sectionY);
        DataLayer blockLight = light.getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
        DataLayer skyLight = null;
        boolean fromAbove = false;
        if (hasSkyLight) {
            LayerLightEventListener sky = light.getLayerListener(LightLayer.SKY);
            // SkyLightSectionStorage: a section with no light data takes the bottom row of the nearest section above that has some, else full light.
            for (int y = sectionY; y <= maxSection && skyLight == null; y++) {
                DataLayer layer = sky.getDataLayerData(SectionPos.of(chunk.getPos(), y));
                if (layer != null) {
                    skyLight = layer.copy();
                    fromAbove = y != sectionY;
                }
            }
        }
        // LevelChunkSection swaps in a new biome container instead of writing into the one it has, so holding it is a snapshot.
        sections.put(pos.asLong(), new SectionCopy(
            section.hasOnlyAir() ? null : section.getStates().copy(), section.getBiomes(), blockLight == null ? null : blockLight.copy(), skyLight, fromAbove
        ));
    }

    void forgetColumn(int chunkX, int chunkZ) {
        for (int y = minSection; y < maxSection; y++) sections.remove(SectionPos.asLong(chunkX, y, chunkZ));
    }

    @Nullable SectionCopy section(int sectionX, int sectionY, int sectionZ) {
        return sections.get(SectionPos.asLong(sectionX, sectionY, sectionZ));
    }

    @Nullable SectionCopy sectionAt(BlockPos pos) {
        return section(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    static BlockState blockState(@Nullable SectionCopy section, BlockPos pos) {
        if (section == null || section.blocks() == null) return AIR;
        return section.blocks().get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    static int blockLight(@Nullable SectionCopy section, BlockPos pos) {
        if (section == null || section.blockLight() == null) return 0;
        return section.blockLight().get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    int skyLight(@Nullable SectionCopy section, BlockPos pos) {
        if (!hasSkyLight) return 0;
        if (section == null) return SectionPos.blockToSectionCoord(pos.getY()) < minSection ? 0 : FULL_LIGHT;
        if (section.skyLight() == null) return FULL_LIGHT;
        return section.skyLight().get(pos.getX() & 15, section.skyLightFromSectionAbove() ? 0 : pos.getY() & 15, pos.getZ() & 15);
    }

    Holder<Biome> noiseBiome(@Nullable SectionCopy section, int quartX, int clampedQuartY, int quartZ) {
        if (section == null) return biomeOutsideCopies;
        return section.biomes().get(quartX & 3, clampedQuartY & 3, quartZ & 3);
    }

    int clampQuartY(int quartY) {
        return Mth.clamp(quartY, QuartPos.fromSection(minSection), QuartPos.fromSection(maxSection) - 1);
    }

    float shade(Direction direction, boolean shade) {
        return shading.shade(direction, shade);
    }

    float shadeFacingWorld(Vector3fc normal) {
        return shading.shadeFacingWorld(normal);
    }

    float shade(float normalX, float normalY, float normalZ, boolean shade) {
        return shading.shade(normalX, normalY, normalZ, shade);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return blockState(sectionAt(pos), pos);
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
        SectionCopy section = sectionAt(pos);
        return layer == LightLayer.SKY ? skyLight(section, pos) : blockLight(section, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        SectionCopy section = sectionAt(pos);
        return Math.max(blockLight(section, pos), skyLight(section, pos) - darkening);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        throw new UnsupportedOperationException("section copies keep light values, not a light engine");
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return shade(direction, shade);
    }

    @Override
    public float getShade(float normalX, float normalY, float normalZ, boolean shade) {
        return shade(normalX, normalY, normalZ, shade);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(biomeManager.getBiome(pos).value(), pos.getX(), pos.getZ());
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        int clampedY = clampQuartY(quartY);
        return noiseBiome(section(QuartPos.toSection(quartX), QuartPos.toSection(clampedY), QuartPos.toSection(quartZ)), quartX, clampedY, quartZ);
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
