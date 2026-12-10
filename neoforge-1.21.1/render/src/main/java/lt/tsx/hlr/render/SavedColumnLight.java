package lt.tsx.hlr.render;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.ticks.ProtoChunkTicks;
import org.jetbrains.annotations.Nullable;

final class SavedColumnLight {
    private SavedColumnLight() {
    }

    // Light spreads at most 15 blocks, so the eight surrounding columns are all that can light this one.
    static SectionLight calculate(ServerLevel level, ChunkPos column, Map<ChunkPos, SavedColumn> columnAndNeighbours) {
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Map<ChunkPos, ProtoChunk> chunks = new HashMap<>();
        columnAndNeighbours.forEach((pos, saved) -> {
            if (saved.sections() != null) chunks.put(pos, new ProtoChunk(
                pos, UpgradeData.EMPTY, saved.sections(), new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), level, biomes, null
            ));
        });
        LevelLightEngine engine = new LevelLightEngine(new LightChunkGetter() {
            @Override
            public @Nullable LightChunk getChunkForLighting(int chunkX, int chunkZ) {
                return chunks.get(new ChunkPos(chunkX, chunkZ));
            }

            @Override
            public BlockGetter getLevel() {
                return level;
            }
        }, true, level.dimensionType().hasSkyLight());
        engine.retainData(column, true);
        chunks.forEach((pos, chunk) -> {
            chunk.initializeLightSources();
            LevelChunkSection[] sections = chunk.getSections();
            for (int index = 0; index < sections.length; index++) {
                if (!sections[index].hasOnlyAir()) engine.updateSectionStatus(SectionPos.of(pos, level.getSectionYFromSectionIndex(index)), false);
            }
        });
        for (ChunkPos pos : chunks.keySet()) {
            engine.setLightEnabled(pos, true);
            engine.propagateLightSources(pos);
        }
        engine.runLightUpdates();

        Map<LightLayer, Map<SectionPos, DataLayer>> calculated = new HashMap<>();
        for (LightLayer layer : LightLayer.values()) {
            Map<SectionPos, DataLayer> sections = new HashMap<>();
            for (int y = engine.getMinLightSection(); y < engine.getMaxLightSection(); y++) {
                SectionPos section = SectionPos.of(column, y);
                DataLayer data = engine.getLayerListener(layer).getDataLayerData(section);
                if (data != null) sections.put(section, data.copy());
            }
            calculated.put(layer, sections);
        }
        return (layer, section) -> calculated.get(layer).get(section);
    }
}
