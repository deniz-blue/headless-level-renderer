package lt.tsx.hlr.render;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkType;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.ticks.LevelChunkTicks;
import org.jspecify.annotations.Nullable;

record SavedColumn(@Nullable SerializableChunkData chunk, List<CompoundTag> entities, @Nullable SectionLight calculatedLight) {
    static final SavedColumn NEVER_GENERATED = new SavedColumn(null, List.of(), null);

    static SavedColumn parse(ServerLevel level, Optional<CompoundTag> chunk, Optional<CompoundTag> entityChunk) {
        if (chunk.isEmpty()) return NEVER_GENERATED;
        SerializableChunkData data = SerializableChunkData.parse(level, level.palettedContainerFactory(), chunk.get());
        if (data == null || data.chunkStatus().getChunkType() != ChunkType.LEVELCHUNK) return NEVER_GENERATED;
        return new SavedColumn(data, entitiesIn(entityChunk), null);
    }

    // ChunkDeleteLightFix: upgrading a chunk saved before Minecraft 1.21.9 deletes its light, and the game calculates it
    // again when it loads the chunk.
    boolean lacksLight() {
        return chunk != null && !chunk.lightCorrect();
    }

    SavedColumn withLight(SectionLight light) {
        return new SavedColumn(chunk, entities, light);
    }

    LevelChunkSection[] sections(ServerLevel level) {
        LevelChunkSection[] sections = new LevelChunkSection[level.getSectionsCount()];
        for (SerializableChunkData.SectionData section : chunk.sectionData()) {
            int index = level.getSectionIndexFromSectionY(section.y());
            if (index >= 0 && index < sections.length) sections[index] = section.chunkSection();
        }
        for (int index = 0; index < sections.length; index++) {
            if (sections[index] == null) {
                sections[index] = new LevelChunkSection(
                    level.palettedContainerFactory().createForBlockStates(), level.palettedContainerFactory().createForBiomes()
                );
            }
        }
        return sections;
    }

    static List<CompoundTag> entitiesIn(Optional<CompoundTag> entityChunk) {
        return entityChunk.flatMap(tag -> tag.getList("Entities")).orElseGet(ListTag::new).compoundStream().toList();
    }

    DetachedColumn detach(ServerLevel level, ChunkPos pos) {
        if (chunk == null) return DetachedColumn.NEVER_GENERATED;
        LevelChunk detached = new LevelChunk(level, pos, UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, sections(level), null, null);
        for (CompoundTag tag : chunk.blockEntities()) {
            BlockPos at = BlockEntity.getPosFromTag(pos, tag);
            BlockEntity blockEntity = BlockEntity.loadStatic(at, detached.getBlockState(at), tag, level.registryAccess());
            if (blockEntity != null) detached.setBlockEntity(blockEntity);
        }
        SectionLight light = calculatedLight != null ? calculatedLight : savedLight();
        return new DetachedColumn(detached, light, SavedEntities.create(level, entities));
    }

    private SectionLight savedLight() {
        Int2ObjectMap<DataLayer> blockLight = new Int2ObjectOpenHashMap<>();
        Int2ObjectMap<DataLayer> skyLight = new Int2ObjectOpenHashMap<>();
        for (SerializableChunkData.SectionData section : chunk.sectionData()) {
            if (section.blockLight() != null) blockLight.put(section.y(), section.blockLight());
            if (section.skyLight() != null) skyLight.put(section.y(), section.skyLight());
        }
        return (layer, section) -> (layer == LightLayer.SKY ? skyLight : blockLight).get(section.y());
    }
}
