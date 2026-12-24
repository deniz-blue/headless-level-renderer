package lt.tsx.hlr.render;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkType;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.ticks.LevelChunkTicks;
import org.jetbrains.annotations.Nullable;

record SavedColumn(
    LevelChunkSection @Nullable [] sections,
    @Nullable SectionLight light,
    List<CompoundTag> blockEntities,
    List<CompoundTag> entities
) {
    static final SavedColumn NEVER_GENERATED = new SavedColumn(null, null, List.of(), List.of());

    static SavedColumn parse(ServerLevel level, Optional<CompoundTag> chunk, Optional<CompoundTag> entityChunk) {
        if (chunk.isEmpty() || ChunkSerializer.getChunkTypeFromTag(chunk.get()) != ChunkType.LEVELCHUNK) return NEVER_GENERATED;
        LevelChunkSection[] sections = new LevelChunkSection[level.getSectionsCount()];
        Int2ObjectMap<DataLayer> blockLight = new Int2ObjectOpenHashMap<>();
        Int2ObjectMap<DataLayer> skyLight = new Int2ObjectOpenHashMap<>();
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Codec<PalettedContainerRO<Holder<Biome>>> biomeCodec = ChunkSerializer.makeBiomeCodec(biomes);
        for (CompoundTag section : compounds(chunk.get(), "sections")) {
            int y = section.getByte("Y");
            if (section.contains("BlockLight", Tag.TAG_BYTE_ARRAY)) blockLight.put(y, new DataLayer(section.getByteArray("BlockLight")));
            if (section.contains("SkyLight", Tag.TAG_BYTE_ARRAY)) skyLight.put(y, new DataLayer(section.getByteArray("SkyLight")));
            int index = level.getSectionIndexFromSectionY(y);
            if (index >= 0 && index < sections.length) sections[index] = section(section, biomes, biomeCodec);
        }
        // ChunkDeleteLightFix: upgrading a chunk saved before Minecraft 1.20 deletes its light, and the game calculates it
        // again when it loads the chunk.
        SectionLight light = chunk.get().getBoolean("isLightOn")
            ? (layer, section) -> (layer == LightLayer.SKY ? skyLight : blockLight).get(section.y())
            : null;
        return new SavedColumn(sections, light, compounds(chunk.get(), "block_entities"), entitiesIn(entityChunk));
    }

    boolean lacksLight() {
        return sections != null && light == null;
    }

    SavedColumn withLight(SectionLight calculated) {
        return new SavedColumn(sections, calculated, blockEntities, entities);
    }

    static List<CompoundTag> entitiesIn(Optional<CompoundTag> entityChunk) {
        return entityChunk.map(tag -> compounds(tag, "Entities")).orElse(List.of());
    }

    Detachment detachment(ServerLevel level, ChunkPos pos) {
        return new Detachment(level, pos);
    }

    final class Detachment {
        private final ServerLevel level;
        private final @Nullable LevelChunk chunk;
        private final List<Entity> entitiesMade = new ArrayList<>();
        private int blockEntitiesLoaded;
        private int entitiesLoaded;

        private Detachment(ServerLevel level, ChunkPos pos) {
            this.level = level;
            chunk = sections == null ? null : new LevelChunk(level, pos, UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, sections, null, null);
        }

        @Nullable DetachedColumn continueFor(long nanos) {
            if (chunk == null) return DetachedColumn.NEVER_GENERATED;
            long start = System.nanoTime();
            while (blockEntitiesLoaded < blockEntities.size()) {
                CompoundTag tag = blockEntities.get(blockEntitiesLoaded++);
                BlockPos at = BlockEntity.getPosFromTag(tag);
                BlockEntity blockEntity = BlockEntity.loadStatic(at, chunk.getBlockState(at), tag, level.registryAccess());
                if (blockEntity != null) chunk.setBlockEntity(blockEntity);
                if (System.nanoTime() - start >= nanos) return null;
            }
            while (entitiesLoaded < entities.size()) {
                entitiesMade.addAll(DetachedEntities.create(level, List.of(entities.get(entitiesLoaded++))));
                if (System.nanoTime() - start >= nanos) return null;
            }
            return new DetachedColumn(chunk, light, entitiesMade);
        }
    }

    private static List<CompoundTag> compounds(CompoundTag tag, String list) {
        ListTag entries = tag.getList(list, Tag.TAG_COMPOUND);
        List<CompoundTag> compounds = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) compounds.add(entries.getCompound(i));
        return compounds;
    }

    private static LevelChunkSection section(CompoundTag tag, Registry<Biome> biomes, Codec<PalettedContainerRO<Holder<Biome>>> biomeCodec) {
        PalettedContainer<BlockState> states = tag.contains("block_states", Tag.TAG_COMPOUND)
            ? ChunkSerializer.BLOCK_STATE_CODEC.parse(NbtOps.INSTANCE, tag.getCompound("block_states")).promotePartial(error -> { }).getOrThrow()
            : new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES);
        PalettedContainerRO<Holder<Biome>> sectionBiomes = tag.contains("biomes", Tag.TAG_COMPOUND)
            ? biomeCodec.parse(NbtOps.INSTANCE, tag.getCompound("biomes")).promotePartial(error -> { }).getOrThrow()
            : new PalettedContainer<>(biomes.asHolderIdMap(), biomes.getHolderOrThrow(Biomes.PLAINS), PalettedContainer.Strategy.SECTION_BIOMES);
        return new LevelChunkSection(states, sectionBiomes);
    }
}
