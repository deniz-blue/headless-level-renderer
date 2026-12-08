package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class LevelView implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final long COPY_BUDGET_NANOS_PER_TICK = 3_000_000;

    private final Level level;
    private final ViewColumns columns;
    private final Executor renderThread;
    private final List<LevelCamera> cameras = new CopyOnWriteArrayList<>();
    private final Queue<Long> changedSections = new ConcurrentLinkedQueue<>();
    private final Map<Boolean, SectionMeshes> meshesBySmoothLighting = new ConcurrentHashMap<>();
    private volatile SubLevelPlots plots = SubLevelPlots.NONE;
    private volatile boolean closed;

    private @Nullable SectionCopies copies;
    private final LongSet copiedColumns = new LongOpenHashSet();

    private LevelView(Level level, Executor renderThread) {
        this.level = level;
        this.columns = ViewColumns.of(level);
        this.renderThread = renderThread;
    }

    public static LevelView open(Level level) {
        LevelView view = new LevelView(level, LevelViews.renderThreadFor(level));
        LevelViews.add(view);
        return view;
    }

    public Level level() {
        return level;
    }

    public LevelCamera createCamera(CameraPose pose, int width, int height) {
        return createCamera(pose, width, height, LevelViewOptions.DEFAULT);
    }

    public synchronized LevelCamera createCamera(CameraPose pose, int width, int height, LevelViewOptions options) {
        if (closed) throw new IllegalStateException("the view is closed");
        LevelCamera camera = new LevelCamera(this, pose, width, height, options);
        cameras.add(camera);
        return camera;
    }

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

    void remove(LevelCamera camera) {
        cameras.remove(camera);
    }

    void sectionChanged(long section) {
        changedSections.add(section);
    }

    boolean isReadyFor(Viewpoint viewpoint, LongSet awaitedColumns) {
        for (long column : awaitedColumns) if (viewpoint.needsCopyOf(column)) return false;
        return !meshesBySmoothLighting.get(viewpoint.smoothLighting()).isUnfinishedFor(viewpoint);
    }

    void tick() {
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
        forgetColumnsOutside(viewpoints);
        copiedColumns.removeIf((long column) -> plots.at(column) == null && columns.isOutdated(column));
        copyChangedSections();
        copySubLevelPlots(viewpoints);
        LongSet awaitedColumns = copyNewColumns(viewpoints, tickStart);
        markCompleteColumnsForMeshing(viewpoints);
        meshesBySmoothLighting.forEach((smooth, meshes) -> meshes.queueNearest(viewpoints.stream().filter(viewpoint -> viewpoint.smoothLighting() == smooth).toList()));
        cameras.forEach(camera -> camera.tick(awaitedColumns));
    }

    private void forgetColumnsOutside(List<Viewpoint> viewpoints) {
        copiedColumns.removeIf((long column) -> {
            boolean outside = plots.at(column) == null && viewpoints.stream().noneMatch(viewpoint -> viewpoint.needsCopyOf(column));
            if (outside) copies.forgetColumn(ChunkPos.getX(column), ChunkPos.getZ(column));
            return outside;
        });
        meshesBySmoothLighting.forEach((smooth, meshes) -> meshes.forgetColumnsExcept(
            column -> viewpoints.stream().anyMatch(viewpoint -> viewpoint.smoothLighting() == smooth && viewpoint.needsMeshOf(column))
        ));
        columns.forgetColumnsExcept(column -> viewpoints.stream().anyMatch(viewpoint -> viewpoint.needsCopyOf(column)));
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

    private LongSet copyNewColumns(List<Viewpoint> viewpoints, long tickStart) {
        LongSet missing = new LongLinkedOpenHashSet();
        for (Viewpoint viewpoint : viewpoints) {
            ChunkPos centre = viewpoint.centre();
            int distance = viewpoint.copyDistanceInChunks();
            for (int x = centre.x - distance; x <= centre.x + distance; x++) {
                for (int z = centre.z - distance; z <= centre.z + distance; z++) {
                    long column = ChunkPos.asLong(x, z);
                    if (!copiedColumns.contains(column)) missing.add(column);
                }
            }
        }
        List<ChunkPos> nearestFirst = new ArrayList<>(missing.size());
        for (long column : missing) nearestFirst.add(new ChunkPos(column));
        nearestFirst.sort(Comparator.comparingInt(column -> viewpoints.stream().mapToInt(viewpoint -> column.distanceSquared(viewpoint.centre())).min().orElse(0)));
        LongSet awaited = new LongOpenHashSet();
        boolean outOfTime = false;
        for (ChunkPos column : nearestFirst) {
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
                    if (neighbourhoodCopied(x, z)) meshes.addColumn(ChunkPos.asLong(x, z));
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
