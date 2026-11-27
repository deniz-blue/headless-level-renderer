package lt.tsx.headlessmc.render;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;

public class ChunkSectionsLevel implements BlockAndTintGetter {
    private static final Codec<PalettedContainer<BlockState>> BLOCK_STATES = PalettedContainer.codecRW(
        Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState()
    );
    private static final int OVERWORLD_MIN_Y = -64;
    private static final int OVERWORLD_HEIGHT = 384;
    private static final int PLAINS_GRASS = 0x91BD59;
    private static final int PLAINS_FOLIAGE = 0x77AB2F;
    private static final int PLAINS_WATER = 0x3F76E4;

    private final Long2ObjectOpenHashMap<PalettedContainer<BlockState>[]> chunks;

    private ChunkSectionsLevel(Long2ObjectOpenHashMap<PalettedContainer<BlockState>[]> chunks) {
        this.chunks = chunks;
    }

    public static ChunkSectionsLevel around(ChunkPos center, int radiusInChunks, Function<ChunkPos, PalettedContainer<BlockState>[]> sectionsOf) {
        Long2ObjectOpenHashMap<PalettedContainer<BlockState>[]> chunks = new Long2ObjectOpenHashMap<>();
        chunks.defaultReturnValue(emptySections());
        for (int x = center.x - radiusInChunks; x <= center.x + radiusInChunks; x++) {
            for (int z = center.z - radiusInChunks; z <= center.z + radiusInChunks; z++) {
                PalettedContainer<BlockState>[] sections = sectionsOf.apply(new ChunkPos(x, z));
                if (sections != null) chunks.put(ChunkPos.asLong(x, z), sections);
            }
        }
        return new ChunkSectionsLevel(chunks);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return blockState(chunkSections(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())), pos);
    }

    BlockState blockState(PalettedContainer<BlockState>[] chunkSections, BlockPos pos) {
        int index = getSectionIndex(pos.getY());
        if (index < 0 || index >= chunkSections.length || chunkSections[index] == null) return Blocks.AIR.defaultBlockState();
        return chunkSections[index].get(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    public @Nullable PalettedContainer<BlockState> section(int sectionX, int sectionY, int sectionZ) {
        PalettedContainer<BlockState>[] sections = chunkSections(sectionX, sectionZ);
        int index = getSectionIndexFromSectionY(sectionY);
        return index < 0 || index >= sections.length ? null : sections[index];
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
    public float getShade(Direction direction, boolean shade) {
        if (!shade) return 1.0F;
        return switch (direction) {
            case DOWN -> 0.5F;
            case UP -> 1.0F;
            case NORTH, SOUTH -> 0.8F;
            case WEST, EAST -> 0.6F;
        };
    }

    @Override
    public LevelLightEngine getLightEngine() {
        throw new UnsupportedOperationException("a chunk sections level is drawn fully lit");
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return layer == LightLayer.SKY ? 15 : 0;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return 15 - darkening;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        if (resolver == BiomeColors.GRASS_COLOR_RESOLVER) return PLAINS_GRASS;
        if (resolver == BiomeColors.FOLIAGE_COLOR_RESOLVER) return PLAINS_FOLIAGE;
        if (resolver == BiomeColors.WATER_COLOR_RESOLVER) return PLAINS_WATER;
        return -1;
    }

    @Override
    public int getMinBuildHeight() {
        return OVERWORLD_MIN_Y;
    }

    @Override
    public int getHeight() {
        return OVERWORLD_HEIGHT;
    }

    public PalettedContainer<BlockState>[] chunkSections(int chunkX, int chunkZ) {
        return chunks.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    @SuppressWarnings("unchecked")
    public static PalettedContainer<BlockState>[] emptySections() {
        return new PalettedContainer[OVERWORLD_HEIGHT / SectionPos.SECTION_SIZE];
    }

    public static PalettedContainer<BlockState>[] copySections(LevelChunk chunk) {
        PalettedContainer<BlockState>[] sections = emptySections();
        LevelChunkSection[] source = chunk.getSections();
        for (int i = 0; i < source.length && i < sections.length; i++) sections[i] = copySection(source[i]);
        return sections;
    }

    public static @Nullable PalettedContainer<BlockState> copySection(LevelChunkSection section) {
        return section.hasOnlyAir() ? null : section.getStates().copy();
    }

    public static PalettedContainer<BlockState>[] sectionsFromNbt(@Nullable CompoundTag chunk) {
        PalettedContainer<BlockState>[] sections = emptySections();
        if (chunk == null) return sections;
        for (Tag entry : chunk.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag section = (CompoundTag) entry;
            int index = section.getByte("Y") - SectionPos.blockToSectionCoord(OVERWORLD_MIN_Y);
            if (index < 0 || index >= sections.length || !section.contains("block_states", Tag.TAG_COMPOUND)) continue;
            sections[index] = BLOCK_STATES.parse(NbtOps.INSTANCE, section.getCompound("block_states")).getOrThrow();
        }
        return sections;
    }
}
