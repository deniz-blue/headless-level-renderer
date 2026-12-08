package lt.tsx.headlessmc.render;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.jspecify.annotations.Nullable;

final class SectionCopies implements BiomeResolver {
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
    private final int minY;
    private final int height;
    private final boolean hasSkyLight;
    private final CardinalLighting cardinalLighting;
    private final BiomeManager biomeManager;
    private final Holder<Biome> biomeOutsideCopies;

    SectionCopies(Level level, BlockPos camera) {
        this.minSection = level.getMinSectionY();
        this.maxSection = level.getMaxSectionY();
        this.minY = level.getMinY();
        this.height = level.getHeight();
        this.hasSkyLight = level.dimensionType().hasSkyLight();
        this.cardinalLighting = level.dimensionType().cardinalLightType().get();
        this.biomeManager = level.getBiomeManager().withDifferentSource(this);
        this.biomeOutsideCopies = level.getBiome(camera);
    }

    int minSection() {
        return minSection;
    }

    int maxSection() {
        return maxSection;
    }

    int minY() {
        return minY;
    }

    int height() {
        return height;
    }

    CardinalLighting cardinalLighting() {
        return cardinalLighting;
    }

    void copyColumn(SectionLight light, LevelChunk chunk) {
        for (int y = minSection; y <= maxSection; y++) copySection(light, chunk, y);
    }

    void copySection(SectionLight light, LevelChunk chunk, int sectionY) {
        LevelChunkSection section = chunk.getSections()[sectionY - minSection];
        SectionPos pos = SectionPos.of(chunk.getPos(), sectionY);
        DataLayer blockLight = light.data(LightLayer.BLOCK, pos);
        DataLayer skyLight = null;
        boolean fromAbove = false;
        if (hasSkyLight) {
            // SkyLightSectionStorage: a section with no light data takes the bottom row of the nearest section above that has some, else full light.
            for (int y = sectionY; y <= maxSection + 1 && skyLight == null; y++) {
                DataLayer layer = light.data(LightLayer.SKY, SectionPos.of(chunk.getPos(), y));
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
        for (int y = minSection; y <= maxSection; y++) sections.remove(SectionPos.asLong(chunkX, y, chunkZ));
    }

    @Nullable SectionCopy section(int sectionX, int sectionY, int sectionZ) {
        return sections.get(SectionPos.asLong(sectionX, sectionY, sectionZ));
    }

    private @Nullable SectionCopy sectionAt(BlockPos pos) {
        return section(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    BlockState blockState(BlockPos pos) {
        SectionCopy section = sectionAt(pos);
        if (section == null || section.blocks() == null) return AIR;
        return section.blocks().get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    int brightness(LightLayer layer, BlockPos pos) {
        SectionCopy section = sectionAt(pos);
        return layer == LightLayer.SKY ? skyLight(section, pos) : blockLight(section, pos);
    }

    int rawBrightness(BlockPos pos, int darkening) {
        SectionCopy section = sectionAt(pos);
        return Math.max(blockLight(section, pos), skyLight(section, pos) - darkening);
    }

    int blockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(biomeManager.getBiome(pos).value(), pos.getX(), pos.getZ());
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        int clampedY = Mth.clamp(quartY, QuartPos.fromSection(minSection), QuartPos.fromSection(maxSection + 1) - 1);
        SectionCopy section = section(QuartPos.toSection(quartX), QuartPos.toSection(clampedY), QuartPos.toSection(quartZ));
        if (section == null) return biomeOutsideCopies;
        return section.biomes().get(quartX & 3, clampedY & 3, quartZ & 3);
    }

    private static int blockLight(@Nullable SectionCopy section, BlockPos pos) {
        if (section == null || section.blockLight() == null) return 0;
        return section.blockLight().get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    private int skyLight(@Nullable SectionCopy section, BlockPos pos) {
        if (!hasSkyLight) return 0;
        if (section == null) return SectionPos.blockToSectionCoord(pos.getY()) < minSection ? 0 : FULL_LIGHT;
        if (section.skyLight() == null) return FULL_LIGHT;
        return section.skyLight().get(pos.getX() & 15, section.skyLightFromSectionAbove() ? 0 : pos.getY() & 15, pos.getZ() & 15);
    }
}
