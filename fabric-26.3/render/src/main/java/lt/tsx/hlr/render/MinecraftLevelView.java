package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.LevelViewOptions;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongArrays;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executor;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public final class MinecraftLevelView implements LevelView {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final long COPY_BUDGET_NANOS_PER_TICK = 3_000_000;
    private static final int MAXIMUM_CHANGES_WHILE_WITHOUT_CAMERAS = 20_000;

    private final ServerViewColumns columns;
    private final Executor renderThread;
    private final List<MinecraftLevelCamera> cameras = new CopyOnWriteArrayList<>();
    private final Queue<Long> changedSections = new ConcurrentLinkedQueue<>();
    private final Map<Boolean, SectionMeshes> meshesBySmoothLighting = new ConcurrentHashMap<>();
    private volatile boolean closed;
    private volatile long lastCameraClosedNanos = System.nanoTime();
    private final AtomicInteger changesWithoutCameras = new AtomicInteger();

    private @Nullable SectionCopies copies;
    private final LongSet copiedColumns = new LongOpenHashSet();
    private final LongArrayList columnsCopiedThisTick = new LongArrayList();
    private @Nullable List<ColumnRange> rangesOfLastTick;
    private LongArrayList neededColumnsNearestFirst = new LongArrayList();

    private record ColumnRange(ChunkPos centre, int distanceInChunks, boolean smoothLighting) {
        static ColumnRange of(Viewpoint viewpoint) {
            return new ColumnRange(viewpoint.centre(), viewpoint.distanceInChunks(), viewpoint.smoothLighting());
        }
    }

    MinecraftLevelView(ServerLevel level, Executor renderThread) {
        this.columns = new ServerViewColumns(level);
        this.renderThread = renderThread;
    }

    public ServerLevel level() {
        return columns.level();
    }

    @Override
    public synchronized LevelCamera createCamera(CameraPose pose, int width, int height, LevelViewOptions options) {
        if (closed) throw new IllegalStateException("the view is closed");
        MinecraftLevelCamera camera = new MinecraftLevelCamera(this, pose, width, height, options);
        cameras.add(camera);
        changesWithoutCameras.set(0);
        return camera;
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
        }
        cameras.forEach(camera -> camera.close("the view closed before its frame was drawn"));
        releaseMeshes();
    }

    private void releaseMeshes() {
        renderThread.execute(() -> meshesBySmoothLighting.values().forEach(SectionMeshes::closeOnRenderThread));
    }

    void fail(Throwable failure) {
        cameras.forEach(camera -> camera.fail(failure));
        close();
    }

    Executor renderThread() {
        return renderThread;
    }

    ServerViewColumns columns() {
        return columns;
    }

    @Nullable SectionMeshes meshes(boolean smoothLighting) {
        return meshesBySmoothLighting.get(smoothLighting);
    }

    void remove(MinecraftLevelCamera camera) {
        cameras.remove(camera);
        if (cameras.isEmpty()) lastCameraClosedNanos = System.nanoTime();
    }

    boolean hasBeenWithoutCamerasFor(long nanos) {
        return cameras.isEmpty() && System.nanoTime() - lastCameraClosedNanos >= nanos;
    }

    void sectionChanged(long section) {
        changedSections.add(section);
        if (cameras.isEmpty() && changesWithoutCameras.incrementAndGet() > MAXIMUM_CHANGES_WHILE_WITHOUT_CAMERAS) close();
    }

    boolean isReadyFor(Viewpoint viewpoint, LongList awaitedColumns) {
        for (int i = 0; i < awaitedColumns.size(); i++) if (viewpoint.needsCopyOf(awaitedColumns.getLong(i))) return false;
        return !meshesBySmoothLighting.get(viewpoint.smoothLighting()).isUnfinishedFor(viewpoint);
    }

    void tick() {
        if (cameras.isEmpty()) return;
        long start = System.nanoTime();
        long startCpu = THREADS.getCurrentThreadCpuTime();
        columns.readLevel(this::readChanges);
        if (closed) releaseMeshes();
        long nanos = System.nanoTime() - start;
        long cpuNanos = THREADS.getCurrentThreadCpuTime() - startCpu;
        cameras.forEach(camera -> camera.gameTicked(nanos, cpuNanos));
    }

    private void readChanges() {
        List<Viewpoint> viewpoints = new ArrayList<>();
        cameras.forEach(camera -> camera.addViewpoints(viewpoints));
        if (copies == null) {
            if (viewpoints.isEmpty()) return;
            copies = new SectionCopies(level());
        }
        meshesBySmoothLighting.values().forEach(SectionMeshes::takeBackQueued);
        for (Viewpoint viewpoint : viewpoints) {
            meshesBySmoothLighting.computeIfAbsent(
                viewpoint.smoothLighting(), smooth -> new SectionMeshes(copies, smooth, renderThread)
            );
        }
        List<ColumnRange> ranges = viewpoints.stream().map(ColumnRange::of).toList();
        boolean rangesChanged = !ranges.equals(rangesOfLastTick);
        if (rangesChanged) {
            rangesOfLastTick = ranges;
            Long2IntMap neededColumns = squaredDistancesOfColumnsNeededBy(viewpoints);
            neededColumnsNearestFirst = nearestFirst(neededColumns);
            forgetColumnsOutside(viewpoints, neededColumns);
        }
        copiedColumns.removeIf((long column) -> columns.isOutdated(column));
        copyChangedSections();
        columnsCopiedThisTick.clear();
        LongList awaitedColumns = copyNewColumns();
        if (rangesChanged) {
            markCompleteColumnsForMeshing(viewpoints);
        } else {
            markCompleteColumnsAround(columnsCopiedThisTick, viewpoints);
        }
        meshesBySmoothLighting.forEach((smooth, meshes) -> meshes.queueNearest(viewpoints.stream().filter(viewpoint -> viewpoint.smoothLighting() == smooth).toList()));
        ServerViewAnimations.tick(columns, viewpoints);
        cameras.forEach(camera -> camera.tick(awaitedColumns));
    }

    private static Long2IntLinkedOpenHashMap squaredDistancesOfColumnsNeededBy(List<Viewpoint> viewpoints) {
        Long2IntLinkedOpenHashMap squaredDistances = new Long2IntLinkedOpenHashMap();
        squaredDistances.defaultReturnValue(Integer.MAX_VALUE);
        for (Viewpoint viewpoint : viewpoints) {
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.copyDistanceInChunks();
            for (int x = centre.x() - distance; x <= centre.x() + distance; x++) {
                for (int z = centre.z() - distance; z <= centre.z() + distance; z++) {
                    long column = ChunkPos.pack(x, z);
                    int squared = (x - centre.x()) * (x - centre.x()) + (z - centre.z()) * (z - centre.z());
                    if (squared < squaredDistances.get(column)) squaredDistances.put(column, squared);
                }
            }
        }
        return squaredDistances;
    }

    private void forgetColumnsOutside(List<Viewpoint> viewpoints, Long2IntMap neededColumns) {
        copiedColumns.removeIf((long column) -> {
            boolean outside = !neededColumns.containsKey(column);
            if (outside) copies.forgetColumn(ChunkPos.getX(column), ChunkPos.getZ(column));
            return outside;
        });
        meshesBySmoothLighting.forEach((smooth, meshes) -> meshes.forgetColumnsExcept(column -> anyMeshes(viewpoints, smooth, column)));
        columns.forgetColumnsExcept(neededColumns::containsKey);
    }

    private static boolean anyMeshes(List<Viewpoint> viewpoints, boolean smoothLighting, long column) {
        for (Viewpoint viewpoint : viewpoints) {
            if (viewpoint.smoothLighting() == smoothLighting && viewpoint.needsMeshOf(column)) return true;
        }
        return false;
    }

    private void copyChangedSections() {
        LongSet seen = new LongOpenHashSet();
        Long section;
        while ((section = changedSections.poll()) != null) {
            if (!seen.add(section.longValue())) continue;
            int x = SectionPos.x(section);
            int y = SectionPos.y(section);
            int z = SectionPos.z(section);
            long column = ChunkPos.pack(x, z);
            if (!copiedColumns.contains(column) || y < copies.minSection() || y > copies.maxSection()) continue;
            LevelChunk chunk = columns.chunkInMemory(x, z);
            if (chunk == null) continue;
            copies.copySection(SectionLight.of(level().getLightEngine()), chunk, y);
            long changed = section;
            meshesBySmoothLighting.values().forEach(meshes -> meshes.sectionCopied(changed));
        }
    }

    private static LongArrayList nearestFirst(Long2IntMap squaredDistances) {
        LongArrayList columns = new LongArrayList(squaredDistances.keySet());
        LongArrays.mergeSort(columns.elements(), 0, columns.size(), (first, second) -> Integer.compare(squaredDistances.get(first), squaredDistances.get(second)));
        return columns;
    }

    private LongList copyNewColumns() {
        LongList awaited = new LongArrayList();
        long nanosSpentCopying = 0;
        for (int i = 0; i < neededColumnsNearestFirst.size(); i++) {
            long key = neededColumnsNearestFirst.getLong(i);
            if (copiedColumns.contains(key)) continue;
            ChunkPos column = ChunkPos.unpack(key);
            if (nanosSpentCopying > COPY_BUDGET_NANOS_PER_TICK) {
                awaited.add(key);
                continue;
            }
            long copyStart = System.nanoTime();
            if (columns.copy(copies, column)) {
                copiedColumns.add(key);
                columnsCopiedThisTick.add(key);
                meshesBySmoothLighting.values().forEach(meshes -> meshes.columnCopied(key));
            } else {
                awaited.add(key);
            }
            nanosSpentCopying += System.nanoTime() - copyStart;
        }
        return awaited;
    }

    private void markCompleteColumnsForMeshing(List<Viewpoint> viewpoints) {
        for (Viewpoint viewpoint : viewpoints) {
            SectionMeshes meshes = meshesBySmoothLighting.get(viewpoint.smoothLighting());
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.distanceInChunks();
            for (int x = centre.x() - distance; x <= centre.x() + distance; x++) {
                for (int z = centre.z() - distance; z <= centre.z() + distance; z++) {
                    long column = ChunkPos.pack(x, z);
                    if (!meshes.hasColumn(column) && neighbourhoodCopied(x, z)) meshes.addColumn(column);
                }
            }
        }
    }

    private void markCompleteColumnsAround(LongArrayList copied, List<Viewpoint> viewpoints) {
        for (int i = 0; i < copied.size(); i++) {
            int copiedX = ChunkPos.getX(copied.getLong(i));
            int copiedZ = ChunkPos.getZ(copied.getLong(i));
            for (int x = copiedX - 1; x <= copiedX + 1; x++) {
                for (int z = copiedZ - 1; z <= copiedZ + 1; z++) {
                    long column = ChunkPos.pack(x, z);
                    for (Viewpoint viewpoint : viewpoints) {
                        if (!viewpoint.needsMeshOf(column)) continue;
                        SectionMeshes meshes = meshesBySmoothLighting.get(viewpoint.smoothLighting());
                        if (!meshes.hasColumn(column) && neighbourhoodCopied(x, z)) meshes.addColumn(column);
                    }
                }
            }
        }
    }

    private boolean neighbourhoodCopied(int chunkX, int chunkZ) {
        for (int x = chunkX - 1; x <= chunkX + 1; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                if (!copiedColumns.contains(ChunkPos.pack(x, z))) return false;
            }
        }
        return true;
    }
}
