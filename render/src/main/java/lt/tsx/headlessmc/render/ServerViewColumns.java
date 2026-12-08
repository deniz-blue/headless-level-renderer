package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class ServerViewColumns implements ViewColumns {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<ServerViewColumns> READING = new ThreadLocal<>();

    private final ServerLevel level;
    private final SavedColumnFiles files;
    private final RandomSource random = RandomSource.create();
    private final Long2ObjectMap<LevelChunk> copiedFromMemory = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<CompletableFuture<SavedColumn>> reads = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<DetachedColumn> detached = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LevelChunk> emptyChunks = new Long2ObjectOpenHashMap<>();
    private @Nullable SectionCopies copies;

    ServerViewColumns(ServerLevel level) {
        this.level = level;
        this.files = new SavedColumnFiles(level);
    }

    public static @Nullable ServerViewColumns reading() {
        return READING.get();
    }

    @Override
    public Level level() {
        return level;
    }

    @Override
    public void readLevel(Runnable reading) {
        RandomSource levelRandom = level.random;
        level.random = random;
        READING.set(this);
        try {
            reading.run();
        } finally {
            READING.remove();
            level.random = levelRandom;
        }
    }

    @Override
    public boolean copy(SectionCopies copies, ChunkPos column) {
        this.copies = copies;
        long key = column.toLong();
        LevelChunk loaded = inMemory(level, column.x, column.z);
        if (loaded != null) {
            reads.remove(key);
            detached.remove(key);
            copiedFromMemory.put(key, loaded);
            copies.copyColumn(SectionLight.of(level.getLightEngine()), loaded);
            return true;
        }
        CompletableFuture<SavedColumn> read = reads.computeIfAbsent(key, ignored -> files.read(column));
        if (!read.isDone()) return false;
        reads.remove(key);
        copiedFromMemory.remove(key);
        DetachedColumn saved = detach(read, column);
        detached.put(key, saved);
        if (saved.chunk() == null) copies.forgetColumn(column.x, column.z);
        else copies.copyColumn(saved.light(), saved.chunk());
        return true;
    }

    @Override
    public @Nullable LevelChunk chunk(int chunkX, int chunkZ) {
        LevelChunk loaded = inMemory(level, chunkX, chunkZ);
        if (loaded != null) return loaded;
        DetachedColumn saved = detached.get(ChunkPos.asLong(chunkX, chunkZ));
        return saved == null ? null : saved.chunk();
    }

    @Override
    public List<Entity> entities(AABB area) {
        List<Entity> entities = new ArrayList<>(ViewColumns.super.entities(area));
        detached.long2ObjectEntrySet().forEach(column -> {
            if (level.areEntitiesLoaded(column.getLongKey())) return;
            for (Entity entity : column.getValue().entities()) if (entity.getBoundingBox().intersects(area)) entities.add(entity);
        });
        return entities;
    }

    @Override
    public boolean isOutdated(long column) {
        LevelChunk loaded = inMemory(level, ChunkPos.getX(column), ChunkPos.getZ(column));
        return detached.containsKey(column) ? loaded != null : loaded != copiedFromMemory.get(column);
    }

    @Override
    public void forgetOutside(ChunkPos centre, int distanceInChunks) {
        for (Long2ObjectMap<?> columns : List.of(copiedFromMemory, reads, detached, emptyChunks)) {
            columns.keySet().removeIf((long column) -> centre.getChessboardDistance(new ChunkPos(column)) > distanceInChunks);
        }
    }

    public @Nullable LevelChunk chunkWithoutLoading(ServerLevel asked, int chunkX, int chunkZ, boolean required) {
        LevelChunk chunk = asked == level ? chunk(chunkX, chunkZ) : inMemory(asked, chunkX, chunkZ);
        if (chunk != null || !required) return chunk;
        if (asked != level) return emptyChunk(asked, new ChunkPos(chunkX, chunkZ));
        return emptyChunks.computeIfAbsent(ChunkPos.asLong(chunkX, chunkZ), key -> emptyChunk(level, new ChunkPos(key)));
    }

    public @Nullable BlockAndTintGetter detachedLightAt(Level asked, BlockPos pos) {
        return asked == level && detached.containsKey(ChunkPos.asLong(pos)) ? copies : null;
    }

    private DetachedColumn detach(CompletableFuture<SavedColumn> read, ChunkPos column) {
        try {
            return read.join().detach(level, column);
        } catch (CompletionException e) {
            LOGGER.error("Reading chunk {} of {} from disk failed; the view draws it empty", column, level.dimension().location(), e.getCause());
            return DetachedColumn.NEVER_GENERATED;
        }
    }

    private static LevelChunk emptyChunk(ServerLevel level, ChunkPos pos) {
        return new EmptyLevelChunk(level, pos, level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS));
    }

    // ChunkMap keeps a full chunk, and its unsaved changes, past the point where getChunkNow stops returning it.
    private static @Nullable LevelChunk inMemory(ServerLevel level, int chunkX, int chunkZ) {
        LevelChunk loaded = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (loaded != null) return loaded;
        ChunkMap chunks = level.getChunkSource().chunkMap;
        long key = ChunkPos.asLong(chunkX, chunkZ);
        ChunkHolder holder = chunks.getVisibleChunkIfPresent(key);
        if (holder == null) holder = chunks.pendingUnloads.get(key);
        return holder != null && holder.getChunkIfPresentUnchecked(ChunkStatus.FULL) instanceof LevelChunk full ? full : null;
    }
}
