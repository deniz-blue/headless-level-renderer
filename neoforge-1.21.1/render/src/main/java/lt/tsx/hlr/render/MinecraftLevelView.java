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
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class MinecraftLevelView implements LevelView {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final long COPY_BUDGET_NANOS_PER_TICK = 3_000_000;
    private static final int MAXIMUM_CHANGES_WHILE_WITHOUT_CAMERAS = 20_000;

    private final Level level;
    private final ViewColumns columns;
    private final Executor renderThread;
    private final List<MinecraftLevelCamera> cameras = new CopyOnWriteArrayList<>();
    private final Queue<Long> changedSections = new ConcurrentLinkedQueue<>();
    private final Map<Boolean, SectionMeshes> meshesBySmoothLighting = new ConcurrentHashMap<>();
    private volatile SubLevelPlots plots = SubLevelPlots.NONE;
    private volatile boolean closed;
    private volatile long lastCameraClosedNanos = System.nanoTime();
    private final AtomicInteger changesWithoutCameras = new AtomicInteger();

    private @Nullable SectionCopies copies;
    private final LongSet copiedColumns = new LongOpenHashSet();

    MinecraftLevelView(Level level, Executor renderThread) {
        this.level = level;
        this.columns = ViewColumns.of(level);
        this.renderThread = renderThread;
    }

    public Level level() {
        return level;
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

    ViewColumns columns() {
        return columns;
    }

    SubLevelPlots plots() {
        return plots;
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

    boolean hasCameras() {
        return !cameras.isEmpty();
    }

    boolean canTakePictureAt(CameraPose pose) {
        SectionCopies copies = this.copies;
        return copies == null || copies.hasBiomeOutsideCopies(level.getBiome(BlockPos.containing(pose.x(), pose.y(), pose.z())));
    }

    void sectionChanged(long section) {
        changedSections.add(section);
        if (cameras.isEmpty() && changesWithoutCameras.incrementAndGet() > MAXIMUM_CHANGES_WHILE_WITHOUT_CAMERAS) close();
    }

    boolean isReadyFor(Viewpoint viewpoint, LongSet awaitedColumns) {
        for (long column : awaitedColumns) if (viewpoint.needsCopyOf(column)) return false;
        return !meshesBySmoothLighting.get(viewpoint.smoothLighting()).isUnfinishedFor(viewpoint);
    }

    void tick() {
        if (cameras.isEmpty()) return;
        long start = System.nanoTime();
        long startCpu = THREADS.getCurrentThreadCpuTime();
        columns.readLevel(() -> readChanges(start));
        if (closed) releaseMeshes();
        long nanos = System.nanoTime() - start;
        long cpuNanos = THREADS.getCurrentThreadCpuTime() - startCpu;
        cameras.forEach(camera -> camera.gameTicked(nanos, cpuNanos));
    }

    private void readChanges(long tickStart) {
        List<Viewpoint> viewpoints = new ArrayList<>();
        cameras.forEach(camera -> camera.addViewpoints(viewpoints));
        if (copies == null) {
            if (viewpoints.isEmpty()) return;
            CameraPose first = viewpoints.getFirst().pose();
            copies = new SectionCopies(level, BlockPos.containing(first.x(), first.y(), first.z()));
        }
        meshesBySmoothLighting.values().forEach(SectionMeshes::takeBackQueued);
        for (Viewpoint viewpoint : viewpoints) {
            meshesBySmoothLighting.computeIfAbsent(
                viewpoint.smoothLighting(), smooth -> new SectionMeshes(copies, this::plots, smooth, bakesPlotShade(), renderThread)
            );
        }
        Long2IntLinkedOpenHashMap neededColumns = squaredDistancesOfColumnsNeededBy(viewpoints);
        forgetColumnsOutside(viewpoints, neededColumns);
        copiedColumns.removeIf((long column) -> plots.at(column) == null && columns.isOutdated(column));
        copyChangedSections();
        copySubLevelPlots(viewpoints);
        LongSet awaitedColumns = copyNewColumns(neededColumns, tickStart);
        markCompleteColumnsForMeshing(viewpoints);
        meshesBySmoothLighting.forEach((smooth, meshes) -> meshes.queueNearest(viewpoints.stream().filter(viewpoint -> viewpoint.smoothLighting() == smooth).toList()));
        if (!level.isClientSide()) ServerViewAnimations.tick(columns, viewpoints);
        cameras.forEach(camera -> camera.tick(awaitedColumns));
    }

    private static Long2IntLinkedOpenHashMap squaredDistancesOfColumnsNeededBy(List<Viewpoint> viewpoints) {
        Long2IntLinkedOpenHashMap squaredDistances = new Long2IntLinkedOpenHashMap();
        squaredDistances.defaultReturnValue(Integer.MAX_VALUE);
        for (Viewpoint viewpoint : viewpoints) {
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.copyDistanceInChunks();
            for (int x = centre.x - distance; x <= centre.x + distance; x++) {
                for (int z = centre.z - distance; z <= centre.z + distance; z++) {
                    long column = ChunkPos.asLong(x, z);
                    int squared = (x - centre.x) * (x - centre.x) + (z - centre.z) * (z - centre.z);
                    if (squared < squaredDistances.get(column)) squaredDistances.put(column, squared);
                }
            }
        }
        return squaredDistances;
    }

    private void forgetColumnsOutside(List<Viewpoint> viewpoints, Long2IntMap neededColumns) {
        copiedColumns.removeIf((long column) -> {
            boolean outside = plots.at(column) == null && !neededColumns.containsKey(column);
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
            long column = ChunkPos.asLong(x, z);
            if (!copiedColumns.contains(column) || y < copies.minSection() || y >= copies.maxSection()) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk == null) continue;
            SubLevelPlot plot = plots.at(column);
            copies.copySection(SectionLight.of(plot == null ? level.getLightEngine() : plot.light()), chunk, y);
            long changed = section;
            meshesBySmoothLighting.values().forEach(meshes -> meshes.sectionCopied(changed));
        }
    }

    private LongSet copyNewColumns(Long2IntMap neededColumns, long tickStart) {
        LongArrayList missing = new LongArrayList();
        for (long column : neededColumns.keySet()) if (!copiedColumns.contains(column)) missing.add(column);
        LongArrays.mergeSort(missing.elements(), 0, missing.size(), (first, second) -> Integer.compare(neededColumns.get(first), neededColumns.get(second)));
        LongSet awaited = new LongOpenHashSet();
        boolean outOfTime = false;
        for (long key : missing) {
            ChunkPos column = new ChunkPos(key);
            outOfTime = outOfTime || System.nanoTime() - tickStart > COPY_BUDGET_NANOS_PER_TICK;
            if (outOfTime) {
                awaited.add(column.toLong());
                continue;
            }
            if (!columns.copy(copies, column)) {
                if (!level.isClientSide()) awaited.add(column.toLong());
                continue;
            }
            copiedColumns.add(column.toLong());
            meshesBySmoothLighting.values().forEach(meshes -> meshes.columnCopied(column.toLong()));
        }
        return awaited;
    }

    private void markCompleteColumnsForMeshing(List<Viewpoint> viewpoints) {
        for (Viewpoint viewpoint : viewpoints) {
            SectionMeshes meshes = meshesBySmoothLighting.get(viewpoint.smoothLighting());
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.distanceInChunks();
            for (int x = centre.x - distance; x <= centre.x + distance; x++) {
                for (int z = centre.z - distance; z <= centre.z + distance; z++) {
                    long column = ChunkPos.asLong(x, z);
                    if (!meshes.hasColumn(column) && neighbourhoodCopied(x, z)) meshes.addColumn(column);
                }
            }
        }
    }

    private void copySubLevelPlots(List<Viewpoint> viewpoints) {
        List<SubLevelPlot> inRange = new ArrayList<>();
        for (SubLevelPlot plot : SubLevelPlots.inLevel(level, 1.0F)) {
            if (viewpoints.stream().map(Viewpoint::range).noneMatch((AABB range) -> plot.worldBounds().intersects(range))) continue;
            inRange.add(plot);
            for (LevelChunk chunk : plot.chunks()) if (copiedColumns.add(chunk.getPos().toLong())) copies.copyColumn(SectionLight.of(plot.light()), chunk);
        }
        for (SubLevelPlot plot : inRange) meshesBySmoothLighting.values().forEach(meshes -> meshes.reshadeIfTurned(plot));
        SubLevelPlots current = SubLevelPlots.of(inRange);
        for (long column : plots.columns()) if (current.at(column) == null) forgetColumn(column);
        plots = current;
        for (long column : current.columns()) meshesBySmoothLighting.values().forEach(meshes -> meshes.addColumn(column));
    }

    // On a client, Sable's mixins mesh plot faces unshaded and its shader shades them by the way they face in the world.
    private boolean bakesPlotShade() {
        return !level.isClientSide();
    }

    private void forgetColumn(long column) {
        copies.forgetColumn(ChunkPos.getX(column), ChunkPos.getZ(column));
        copiedColumns.remove(column);
        meshesBySmoothLighting.values().forEach(meshes -> meshes.forgetColumn(column));
    }

    private boolean neighbourhoodCopied(int chunkX, int chunkZ) {
        for (int x = chunkX - 1; x <= chunkX + 1; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                if (!copiedColumns.contains(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }
}
