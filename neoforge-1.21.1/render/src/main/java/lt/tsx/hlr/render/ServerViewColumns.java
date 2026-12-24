package lt.tsx.hlr.render;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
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
    private static final long NANOS_PER_COPY_FOR_DETACHING = 3_000_000;

    private final ServerLevel level;
    private final SavedColumnFiles files;
    private final RandomSource random = RandomSource.create();
    private final Long2ObjectMap<LevelChunk> copiedFromMemory = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<CompletableFuture<SavedColumn>> reads = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<SavedColumn.Detachment> detachments = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<DetachedColumn> detached = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<List<Entity>> entitiesOfDetached = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<CompletableFuture<List<CompoundTag>>> entityReads = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<List<Entity>> savedEntitiesOfChunksInMemory = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<List<Entity>> entitiesCopiedFromMemory = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<LevelChunk> emptyChunks = new Long2ObjectOpenHashMap<>();
    private final Map<Long, LevelChunk> chunksAsCopied = new ConcurrentHashMap<>();
    private volatile @Nullable SectionCopies copies;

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
    public <T> T readFromAnotherThread(Supplier<T> reading) {
        READING.set(this);
        try {
            return reading.get();
        } finally {
            READING.remove();
        }
    }

    @Override
    public boolean copy(SectionCopies copies, ChunkPos column) {
        this.copies = copies;
        long key = column.toLong();
        LevelChunk loaded = inMemory(level, column.x, column.z);
        if (loaded != null) {
            if (!finishReadingUnloadedEntities(column)) return false;
            reads.remove(key);
            detachments.remove(key);
            detached.remove(key);
            entitiesOfDetached.remove(key);
            copiedFromMemory.put(key, loaded);
            keepAsCopied(loaded);
            copies.copyColumn(SectionLight.of(level.getLightEngine()), loaded);
            return true;
        }
        CompletableFuture<SavedColumn> read = reads.computeIfAbsent(key, ignored -> files.read(column));
        if (!read.isDone()) return false;
        DetachedColumn saved = continueDetaching(read, column);
        if (saved == null) return false;
        reads.remove(key);
        detachments.remove(key);
        entityReads.remove(key);
        savedEntitiesOfChunksInMemory.remove(key);
        copiedFromMemory.remove(key);
        entitiesCopiedFromMemory.remove(key);
        detached.put(key, saved);
        if (saved.entities().isEmpty()) entitiesOfDetached.remove(key);
        else entitiesOfDetached.put(key, saved.entities());
        if (saved.chunk() == null) {
            chunksAsCopied.remove(key);
            copies.forgetColumn(column.x, column.z);
        } else {
            chunksAsCopied.put(key, saved.chunk());
            copies.copyColumn(saved.light(), saved.chunk());
        }
        return true;
    }

    @Override
    public void keepAsCopied(LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        chunksAsCopied.put(pos.toLong(), new CopiedChunk(level, chunk));
        AABB column = new AABB(pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ(), pos.getMaxBlockX() + 1, level.getMaxBuildHeight(), pos.getMaxBlockZ() + 1);
        entitiesCopiedFromMemory.put(pos.toLong(), level.getEntities((Entity) null, column, entity -> entity.chunkPosition().equals(pos)));
    }

    @Override
    public @Nullable LevelChunk chunk(int chunkX, int chunkZ) {
        LevelChunk loaded = inMemory(level, chunkX, chunkZ);
        return loaded != null ? loaded : chunksAsCopied.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    @Override
    public @Nullable LevelChunk chunkInMemory(int chunkX, int chunkZ) {
        return inMemory(level, chunkX, chunkZ);
    }

    @Override
    public List<Entity> entities(AABB area) {
        List<Entity> entities = new ArrayList<>(ViewColumns.super.entities(area));
        entitiesOfDetached.long2ObjectEntrySet().forEach(column -> addSavedEntities(entities, column.getLongKey(), column.getValue(), area));
        savedEntitiesOfChunksInMemory.long2ObjectEntrySet().forEach(column -> addSavedEntities(entities, column.getLongKey(), column.getValue(), area));
        entitiesCopiedFromMemory.long2ObjectEntrySet().forEach(column -> addUnloadedEntities(entities, column.getLongKey(), column.getValue(), area));
        return entities;
    }

    @Override
    public boolean isOutdated(long column) {
        LevelChunk loaded = inMemory(level, ChunkPos.getX(column), ChunkPos.getZ(column));
        if (detached.containsKey(column)) return loaded != null;
        return loaded != copiedFromMemory.get(column) || loaded != null && !level.areEntitiesLoaded(column) && !savedEntitiesOfChunksInMemory.containsKey(column);
    }

    @Override
    public void forgetColumnsExcept(Predicate<Long> needed) {
        for (Long2ObjectMap<?> columns : List.of(copiedFromMemory, reads, detachments, detached, entitiesOfDetached, entityReads, savedEntitiesOfChunksInMemory, entitiesCopiedFromMemory, emptyChunks)) {
            columns.keySet().removeIf((long column) -> !needed.test(column));
        }
        chunksAsCopied.keySet().removeIf(column -> !needed.test(column));
    }

    public @Nullable LevelChunk chunkWithoutLoading(ServerLevel asked, int chunkX, int chunkZ, boolean required) {
        boolean onServerThread = asked.getServer().isSameThread();
        LevelChunk chunk;
        if (asked != level) chunk = onServerThread ? inMemory(asked, chunkX, chunkZ) : null;
        else chunk = onServerThread ? chunk(chunkX, chunkZ) : chunksAsCopied.get(ChunkPos.asLong(chunkX, chunkZ));
        if (chunk != null || !required) return chunk;
        if (asked != level || !onServerThread) return emptyChunk(asked, new ChunkPos(chunkX, chunkZ));
        return emptyChunks.computeIfAbsent(ChunkPos.asLong(chunkX, chunkZ), key -> emptyChunk(level, new ChunkPos(key)));
    }

    // The level's light engine drops a chunk's light when it unloads.
    public @Nullable BlockAndTintGetter detachedLightAt(Level asked, BlockPos pos) {
        if (asked != level) return null;
        long key = ChunkPos.asLong(pos);
        boolean copied = chunksAsCopied.containsKey(key);
        if (!level.getServer().isSameThread()) return copied ? copies : null;
        return detached.containsKey(key) || copied && inMemory(level, ChunkPos.getX(key), ChunkPos.getZ(key)) == null ? copies : null;
    }

    // ChunkMap still holds a chunk it is unloading after the entity manager has saved its entities and dropped them.
    private boolean finishReadingUnloadedEntities(ChunkPos column) {
        long key = column.toLong();
        if (level.areEntitiesLoaded(key)) {
            entityReads.remove(key);
            savedEntitiesOfChunksInMemory.remove(key);
            return true;
        }
        CompletableFuture<List<CompoundTag>> read = entityReads.computeIfAbsent(key, ignored -> files.readEntities(column));
        if (!read.isDone()) return false;
        entityReads.remove(key);
        try {
            savedEntitiesOfChunksInMemory.put(key, DetachedEntities.create(level, read.join()));
        } catch (CompletionException e) {
            LOGGER.error("Reading entities of chunk {} of {} from disk failed; the view draws it without them", column, level.dimension().location(), e.getCause());
            savedEntitiesOfChunksInMemory.put(key, List.of());
        }
        return true;
    }

    private void addSavedEntities(List<Entity> entities, long column, List<Entity> saved, AABB area) {
        if (level.areEntitiesLoaded(column)) return;
        for (Entity entity : saved) if (entity.getBoundingBox().intersects(area)) entities.add(entity);
    }

    private void addUnloadedEntities(List<Entity> entities, long column, List<Entity> copied, AABB area) {
        if (inMemory(level, ChunkPos.getX(column), ChunkPos.getZ(column)) != null) return;
        for (Entity entity : copied) {
            if (entity.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK && entity.getBoundingBox().intersects(area)) entities.add(entity);
        }
    }

    private @Nullable DetachedColumn continueDetaching(CompletableFuture<SavedColumn> read, ChunkPos column) {
        try {
            return detachments.computeIfAbsent(column.toLong(), key -> read.join().detachment(level, column)).continueFor(NANOS_PER_COPY_FOR_DETACHING);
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
