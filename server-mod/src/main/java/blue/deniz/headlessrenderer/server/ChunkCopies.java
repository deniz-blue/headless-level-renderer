package blue.deniz.headlessrenderer.server;

import blue.deniz.headlessrenderer.ChunkSectionsLevel;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.slf4j.Logger;

public final class ChunkCopies {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int KEPT_CHUNKS = 4096;
    private static final Map<ServerLevel, ChunkCopies> OF_LEVEL = new WeakHashMap<>();

    private final ServerLevel level;
    private final Long2ObjectOpenHashMap<CopiedChunk> chunks = new Long2ObjectOpenHashMap<>();
    private long refreshes;

    private ChunkCopies(ServerLevel level) {
        this.level = level;
    }

    static ChunkCopies of(ServerLevel level) {
        return OF_LEVEL.computeIfAbsent(level, ChunkCopies::new);
    }

    public static void blockChanged(LevelChunk chunk, BlockPos pos) {
        if (!(chunk.getLevel() instanceof ServerLevel level)) return;
        int sectionIndex = chunk.getSectionIndex(pos.getY());
        MinecraftServer server = level.getServer();
        if (server.isSameThread()) markChanged(level, chunk.getPos(), sectionIndex);
        else server.execute(() -> markChanged(level, chunk.getPos(), sectionIndex));
    }

    private static void markChanged(ServerLevel level, ChunkPos chunk, int sectionIndex) {
        ChunkCopies copies = OF_LEVEL.get(level);
        CopiedChunk copied = copies == null ? null : copies.chunks.get(chunk.toLong());
        if (copied != null) copied.changedSections |= 1L << sectionIndex;
    }

    boolean refresh(ChunkPos center, int radiusInChunks, long deadlineNanos) {
        refreshes++;
        boolean allCopied = true;
        for (int x = center.x - radiusInChunks; x <= center.x + radiusInChunks; x++) {
            for (int z = center.z - radiusInChunks; z <= center.z + radiusInChunks; z++) {
                if (!refresh(x, z)) allCopied = false;
                if (System.nanoTime() > deadlineNanos) return false;
            }
        }
        if (chunks.size() > KEPT_CHUNKS) forgetLeastRecentlyUsed();
        return allCopied;
    }

    ChunkSectionsLevel view(ChunkPos center, int radiusInChunks) {
        Long2ObjectOpenHashMap<PalettedContainer<BlockState>[]> sections = new Long2ObjectOpenHashMap<>();
        sections.defaultReturnValue(ChunkSectionsLevel.emptySections());
        for (int x = center.x - radiusInChunks; x <= center.x + radiusInChunks; x++) {
            for (int z = center.z - radiusInChunks; z <= center.z + radiusInChunks; z++) {
                sections.put(ChunkPos.asLong(x, z), chunks.get(ChunkPos.asLong(x, z)).sections.join());
            }
        }
        return new ChunkSectionsLevel(chunk -> sections.get(chunk.toLong()));
    }

    private boolean refresh(int x, int z) {
        long key = ChunkPos.asLong(x, z);
        CopiedChunk copied = chunks.get(key);
        LevelChunk loaded = level.getChunkSource().getChunkNow(x, z);
        if (copied == null || copied.changedSections != 0 && loaded == null) {
            copied = loaded != null ? new CopiedChunk(copyAll(loaded), true) : new CopiedChunk(readSaved(new ChunkPos(x, z)), false);
            chunks.put(key, copied);
        } else if (loaded != null && !copied.fromLoadedChunk) {
            copied = new CopiedChunk(copyAll(loaded), true);
            chunks.put(key, copied);
        } else if (copied.changedSections != 0) {
            copied.sections = CompletableFuture.completedFuture(copyChanged(loaded, copied.sections.join(), copied.changedSections));
            copied.changedSections = 0;
        }
        copied.lastRefresh = refreshes;
        return copied.sections.isDone();
    }

    private static CompletableFuture<PalettedContainer<BlockState>[]> copyAll(LevelChunk chunk) {
        PalettedContainer<BlockState>[] sections = ChunkSectionsLevel.emptySections();
        LevelChunkSection[] source = chunk.getSections();
        for (int i = 0; i < source.length && i < sections.length; i++) sections[i] = copy(source[i]);
        return CompletableFuture.completedFuture(sections);
    }

    private static PalettedContainer<BlockState>[] copyChanged(LevelChunk chunk, PalettedContainer<BlockState>[] previous, long changedSections) {
        PalettedContainer<BlockState>[] sections = previous.clone();
        LevelChunkSection[] source = chunk.getSections();
        for (int i = 0; i < source.length && i < sections.length; i++) {
            if ((changedSections & 1L << i) != 0) sections[i] = copy(source[i]);
        }
        return sections;
    }

    private static PalettedContainer<BlockState> copy(LevelChunkSection section) {
        return section.hasOnlyAir() ? null : section.getStates().copy();
    }

    private CompletableFuture<PalettedContainer<BlockState>[]> readSaved(ChunkPos chunk) {
        return level.getChunkSource().chunkMap.read(chunk)
            .thenApplyAsync(saved -> ChunkSectionsLevel.sectionsFromNbt(saved.orElse(null)), Util.backgroundExecutor())
            .exceptionally(failure -> {
                LOGGER.error("Could not read saved chunk {} for a level picture", chunk, failure);
                return ChunkSectionsLevel.emptySections();
            });
    }

    private void forgetLeastRecentlyUsed() {
        List<Long2ObjectMap.Entry<CopiedChunk>> oldestFirst = new ArrayList<>(chunks.long2ObjectEntrySet());
        oldestFirst.sort(Comparator.comparingLong(entry -> entry.getValue().lastRefresh));
        for (int i = 0; chunks.size() > KEPT_CHUNKS * 3 / 4; i++) chunks.remove(oldestFirst.get(i).getLongKey());
    }

    private static final class CopiedChunk {
        private final boolean fromLoadedChunk;
        private CompletableFuture<PalettedContainer<BlockState>[]> sections;
        private long changedSections;
        private long lastRefresh;

        private CopiedChunk(CompletableFuture<PalettedContainer<BlockState>[]> sections, boolean fromLoadedChunk) {
            this.sections = sections;
            this.fromLoadedChunk = fromLoadedChunk;
        }
    }
}
