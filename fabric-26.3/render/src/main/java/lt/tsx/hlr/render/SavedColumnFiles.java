package lt.tsx.hlr.render;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

final class SavedColumnFiles {
    private final ServerLevel level;
    private final Path chunkRegions;
    private final Path entityRegions;

    SavedColumnFiles(ServerLevel level) {
        this.level = level;
        Path dimension = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        this.chunkRegions = dimension.resolve("region");
        this.entityRegions = dimension.resolve("entities");
    }

    CompletableFuture<SavedColumn> read(ChunkPos column) {
        return readAsSaved(column).thenCompose(saved -> saved.lacksLight() ? withCalculatedLight(column, saved) : CompletableFuture.completedFuture(saved));
    }

    private CompletableFuture<SavedColumn> withCalculatedLight(ChunkPos column, SavedColumn saved) {
        Map<ChunkPos, CompletableFuture<SavedColumn>> reads = ChunkPos.rangeClosed(column, 1).collect(Collectors.toMap(
            Function.identity(), around -> around.equals(column) ? CompletableFuture.completedFuture(saved) : readAsSaved(around)
        ));
        return CompletableFuture.allOf(reads.values().toArray(CompletableFuture[]::new)).thenApplyAsync(done -> {
            Map<ChunkPos, SavedColumn> columns = new HashMap<>();
            reads.forEach((around, read) -> columns.put(around, read.join()));
            return saved.withLight(SavedColumnLight.calculate(level, column, columns));
        }, Util.backgroundExecutor());
    }

    private CompletableFuture<SavedColumn> readAsSaved(ChunkPos column) {
        // RegionFileStorage creates the region file it is asked to read from.
        String region = "r." + column.getRegionX() + "." + column.getRegionZ() + ".mca";
        if (!Files.exists(chunkRegions.resolve(region))) return CompletableFuture.completedFuture(SavedColumn.NEVER_GENERATED);
        CompletableFuture<Optional<CompoundTag>> entities = Files.exists(entityRegions.resolve(region)) ? readEntityChunk(column) : CompletableFuture.completedFuture(Optional.empty());
        return level.getChunkSource().chunkMap.readChunk(column)
            .thenCombineAsync(entities, (chunk, entityChunk) -> SavedColumn.parse(level, chunk, entityChunk), Util.backgroundExecutor());
    }

    CompletableFuture<List<CompoundTag>> readEntities(ChunkPos column) {
        return readEntityChunk(column).thenApply(SavedColumn::entitiesIn);
    }

    private CompletableFuture<Optional<CompoundTag>> readEntityChunk(ChunkPos column) {
        SimpleRegionStorage storage = ((EntityStorage) level.entityManager.permanentStorage).simpleRegionStorage;
        return storage.read(column).thenApplyAsync(tag -> tag.map(saved -> storage.upgradeChunkTag(saved, -1)), Util.backgroundExecutor());
    }
}
