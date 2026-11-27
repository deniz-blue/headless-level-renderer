package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.VertexSorting;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Subscription;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class LevelView implements AutoCloseable {
    public static final int DISTANCE_IN_CHUNKS = 6;
    public static final float FIELD_OF_VIEW = 70.0F;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final int COPY_DISTANCE_IN_CHUNKS = DISTANCE_IN_CHUNKS + 1;
    private static final long COPY_BUDGET_NANOS_PER_TICK = 3_000_000;
    private static final long UPLOAD_BUDGET_NANOS_PER_TASK = 3_000_000;
    private static final int QUEUED_SECTIONS = 64;
    private static final TicketType<Integer> CHUNK_TICKET = TicketType.create("headlessmc_view", Integer::compareTo);
    private static final AtomicInteger NEXT_TICKET = new AtomicInteger();
    private static final AtomicLong NEXT_MESH_VERSION = new AtomicLong();
    private static final ScheduledExecutorService FRAME_CLOCK = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().name("Level view frame clock").daemon().factory()
    );

    final Level level;
    private final int width;
    private final int height;
    private final Executor renderThread;
    private final @Nullable CompletableFuture<Image> onlyFrame;
    private final int ticket = NEXT_TICKET.getAndIncrement();
    private final Queue<Long> changedSections = new ConcurrentLinkedQueue<>();
    private final Queue<SectionPos> meshQueue = new ConcurrentLinkedQueue<>();
    private final Queue<MeshedSection> meshed = new ConcurrentLinkedQueue<>();
    private final AtomicInteger sectionsMeshing = new AtomicInteger();
    private final AtomicBoolean framePending = new AtomicBoolean();
    private final AtomicBoolean uploadScheduled = new AtomicBoolean();
    private final AtomicReference<EntityMeshes> tessellatedEntities = new AtomicReference<>();
    private volatile Long2ObjectMap<SubLevelPlot> plotOfColumn = Long2ObjectMaps.emptyMap();
    private final FrameStatistics.Counters counters = new FrameStatistics.Counters();
    private volatile Camera camera;
    private volatile @Nullable LevelLighting lighting;
    private volatile @Nullable LevelSky sky;
    private volatile boolean closed;
    private volatile @Nullable Subscription stream;

    private @Nullable SectionCopies copies;
    private final LongSet copiedColumns = new LongOpenHashSet();
    private final LongSet meshedColumns = new LongOpenHashSet();
    private final LongSet meshPending = new LongOpenHashSet();
    private @Nullable ChunkPos ticketCentre;
    private boolean onlyFrameRequested;

    private @Nullable LevelViewRenderer renderer;

    private LevelView(Level level, Camera camera, int width, int height, Executor renderThread, @Nullable CompletableFuture<Image> onlyFrame) {
        if (width < 1 || width > Picture.MAX_SIZE || height < 1 || height > Picture.MAX_SIZE) throw new IllegalArgumentException("view size must be within 1..4096");
        this.level = level;
        this.camera = camera;
        this.width = width;
        this.height = height;
        this.renderThread = renderThread;
        this.onlyFrame = onlyFrame;
    }

    static LevelView streaming(Level level, Camera camera, int width, int height, Executor renderThread) {
        return new LevelView(level, camera, width, height, renderThread, null);
    }

    static LevelView picture(Level level, Camera camera, int width, int height, Executor renderThread) {
        return new LevelView(level, camera, width, height, renderThread, new CompletableFuture<>());
    }

    CompletableFuture<Image> onlyFrame() {
        return onlyFrame;
    }

    public Camera camera() {
        return camera;
    }

    public void moveCamera(Camera camera) {
        this.camera = camera;
    }

    public Subscription stream(int framesPerSecond, Consumer<Image> frames) {
        if (framesPerSecond < 1 || framesPerSecond > 240) throw new IllegalArgumentException("frames per second must be within 1..240");
        if (onlyFrame != null) throw new IllegalStateException("a picture view draws one frame");
        if (stream != null) throw new IllegalStateException("this view is already streaming");
        boolean onClient = level.isClientSide();
        if (onClient) renderThread.execute(() -> LevelViews.clientStreamStarted(framesPerSecond));
        ScheduledFuture<?> clock = FRAME_CLOCK.scheduleAtFixedRate(() -> requestFrame(frames), 0, 1_000_000_000L / framesPerSecond, TimeUnit.NANOSECONDS);
        AtomicBoolean stopped = new AtomicBoolean();
        Subscription subscription = () -> {
            if (!stopped.compareAndSet(false, true)) return;
            clock.cancel(false);
            stream = null;
            if (onClient) renderThread.execute(LevelViews::clientStreamStopped);
        };
        stream = subscription;
        return subscription;
    }

    public FrameStatistics takeStatistics() {
        return counters.takeStatistics();
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        Subscription subscription = stream;
        if (subscription != null) subscription.close();
        if (onlyFrame != null) onlyFrame.completeExceptionally(new IllegalStateException("the view closed before its frame was drawn"));
        renderThread.execute(this::closeOnRenderThread);
    }

    void fail(Throwable failure) {
        if (onlyFrame != null) onlyFrame.completeExceptionally(failure);
        close();
    }

    void sectionChanged(long section) {
        changedSections.add(section);
    }

    long gameThreadNanos() {
        return counters.totalTickNanos();
    }

    void tick() {
        long start = System.nanoTime();
        long startCpu = THREADS.getCurrentThreadCpuTime();
        Camera camera = this.camera;
        BlockPos eye = BlockPos.containing(camera.x(), camera.y(), camera.z());
        ChunkPos centre = new ChunkPos(eye);
        if (copies == null) copies = new SectionCopies(level, eye);
        keepChunksLoaded(centre);
        forgetColumnsOutside(centre);
        copyChangedSections();
        copySubLevelPlots(camera);
        boolean everyColumnCopied = copyNewColumns(centre, start);
        markCompleteColumnsForMeshing(centre);
        queueNearestForMeshing(camera);
        lighting = LevelLighting.of(level);
        sky = LevelSky.of(level, camera);
        boolean drawOnlyFrameNow = onlyFrame != null && !onlyFrameRequested && everyColumnCopied && meshPending.isEmpty() && meshQueue.isEmpty() && sectionsMeshing.get() == 0;
        if (!level.isClientSide() && (stream != null || drawOnlyFrameNow)) offerEntities(EntityMeshes.tessellate(level, camera, width, height, 1.0F));
        if (drawOnlyFrameNow) {
            onlyFrameRequested = true;
            renderThread.execute(this::drawOnlyFrame);
        }
        counters.gameTicked(System.nanoTime() - start, THREADS.getCurrentThreadCpuTime() - startCpu);
    }

    void releaseChunks() {
        if (ticketCentre != null && level instanceof ServerLevel server) {
            server.getChunkSource().removeRegionTicket(CHUNK_TICKET, ticketCentre, COPY_DISTANCE_IN_CHUNKS, ticket);
        }
        ticketCentre = null;
    }

    private void keepChunksLoaded(ChunkPos centre) {
        if (!(level instanceof ServerLevel server) || centre.equals(ticketCentre)) return;
        server.getChunkSource().addRegionTicket(CHUNK_TICKET, centre, COPY_DISTANCE_IN_CHUNKS, ticket);
        releaseChunks();
        ticketCentre = centre;
    }

    private static int chunkDistance(long column, ChunkPos centre) {
        return Math.max(Math.abs(ChunkPos.getX(column) - centre.x), Math.abs(ChunkPos.getZ(column) - centre.z));
    }

    private void forgetColumnsOutside(ChunkPos centre) {
        copiedColumns.removeIf((long column) -> {
            boolean outside = !plotOfColumn.containsKey(column) && chunkDistance(column, centre) > COPY_DISTANCE_IN_CHUNKS;
            if (outside) copies.forgetColumn(ChunkPos.getX(column), ChunkPos.getZ(column));
            return outside;
        });
        meshedColumns.removeIf((long column) -> !plotOfColumn.containsKey(column) && chunkDistance(column, centre) > DISTANCE_IN_CHUNKS);
        meshPending.removeIf((long section) -> !meshedColumns.contains(ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section))));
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
            SubLevelPlot plot = plotOfColumn.get(column);
            copies.copySection(plot == null ? level.getLightEngine() : plot.light(), chunk, y);
            if (meshedColumns.contains(column)) markForMeshing(section);
        }
    }

    private boolean copyNewColumns(ChunkPos centre, long tickStart) {
        List<ChunkPos> missing = new ArrayList<>();
        for (int x = centre.x - COPY_DISTANCE_IN_CHUNKS; x <= centre.x + COPY_DISTANCE_IN_CHUNKS; x++) {
            for (int z = centre.z - COPY_DISTANCE_IN_CHUNKS; z <= centre.z + COPY_DISTANCE_IN_CHUNKS; z++) {
                if (!copiedColumns.contains(ChunkPos.asLong(x, z))) missing.add(new ChunkPos(x, z));
            }
        }
        missing.sort(Comparator.comparingInt(column -> column.distanceSquared(centre)));
        boolean everyColumnCopied = true;
        for (ChunkPos column : missing) {
            if (System.nanoTime() - tickStart > COPY_BUDGET_NANOS_PER_TICK) return false;
            LevelChunk chunk = level.getChunkSource().getChunkNow(column.x, column.z);
            if (chunk == null) {
                if (level instanceof ServerLevel) everyColumnCopied = false;
                continue;
            }
            copies.copyColumn(level.getLightEngine(), chunk);
            copiedColumns.add(column.toLong());
        }
        return everyColumnCopied;
    }

    private void markCompleteColumnsForMeshing(ChunkPos centre) {
        for (int x = centre.x - DISTANCE_IN_CHUNKS; x <= centre.x + DISTANCE_IN_CHUNKS; x++) {
            for (int z = centre.z - DISTANCE_IN_CHUNKS; z <= centre.z + DISTANCE_IN_CHUNKS; z++) {
                long column = ChunkPos.asLong(x, z);
                if (meshedColumns.contains(column) || !neighbourhoodCopied(x, z)) continue;
                meshedColumns.add(column);
                markColumnForMeshing(x, z);
            }
        }
    }

    private void markColumnForMeshing(int x, int z) {
        for (int y = copies.minSection(); y < copies.maxSection(); y++) {
            SectionCopies.SectionCopy copy = copies.section(x, y, z);
            if (copy != null && !copy.isAir()) meshPending.add(SectionPos.asLong(x, y, z));
        }
    }

    private void copySubLevelPlots(Camera camera) {
        double reach = DISTANCE_IN_CHUNKS * 16.0;
        AABB range = new AABB(camera.x() - reach, camera.y() - reach, camera.z() - reach, camera.x() + reach, camera.y() + reach, camera.z() + reach);
        Long2ObjectMap<SubLevelPlot> plots = new Long2ObjectOpenHashMap<>();
        for (SubLevelPlot plot : SubLevelPlot.inLevel(level, 1.0F)) {
            if (!plot.worldBounds().intersects(range)) continue;
            for (LevelChunk chunk : plot.chunks()) {
                long column = chunk.getPos().toLong();
                plots.put(column, plot);
                if (copiedColumns.add(column)) copies.copyColumn(plot.light(), chunk);
            }
        }
        for (long column : plotOfColumn.keySet()) if (!plots.containsKey(column)) forgetColumn(column);
        plotOfColumn = plots;
        for (long column : plots.keySet()) if (meshedColumns.add(column)) markColumnForMeshing(ChunkPos.getX(column), ChunkPos.getZ(column));
    }

    private void forgetColumn(long column) {
        copies.forgetColumn(ChunkPos.getX(column), ChunkPos.getZ(column));
        copiedColumns.remove(column);
        meshedColumns.remove(column);
        meshPending.removeIf((long section) -> ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section)) == column);
    }

    private Vec3 worldCentre(SectionPos section) {
        SubLevelPlot plot = plotOfColumn.get(ChunkPos.asLong(section.x(), section.z()));
        return plot == null ? Vec3.atCenterOf(section.center()) : plot.toWorld(section);
    }

    private VertexSorting sortingFrom(Camera camera, SectionPos section) {
        SubLevelPlot plot = plotOfColumn.get(ChunkPos.asLong(section.x(), section.z()));
        Vec3 eye = plot == null ? new Vec3(camera.x(), camera.y(), camera.z()) : plot.toPlot(camera.x(), camera.y(), camera.z());
        return LevelViewRenderer.sortingFrom(eye, section);
    }

    private boolean neighbourhoodCopied(int chunkX, int chunkZ) {
        for (int x = chunkX - 1; x <= chunkX + 1; x++) {
            for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                if (!copiedColumns.contains(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    private record PendingSection(long key, boolean visible, double distanceSquared) {
        private static final Comparator<PendingSection> MESHING_ORDER =
            Comparator.comparing((PendingSection section) -> !section.visible()).thenComparingDouble(PendingSection::distanceSquared);
    }

    private void queueNearestForMeshing(Camera camera) {
        SectionPos queued;
        while ((queued = meshQueue.poll()) != null) meshPending.add(queued.asLong());
        if (meshPending.isEmpty()) return;
        Frustum frustum = LevelViewRenderer.frustum(camera, width, height);
        PriorityQueue<PendingSection> nearest = new PriorityQueue<>(PendingSection.MESHING_ORDER.reversed());
        LongIterator pending = meshPending.iterator();
        while (pending.hasNext()) {
            long key = pending.nextLong();
            SectionPos pos = SectionPos.of(key);
            Vec3 centre = worldCentre(pos);
            boolean visible = frustum.isVisible(new AABB(centre, centre).inflate(LevelViewRenderer.SECTION_REACH));
            if (onlyFrame != null && !visible) {
                pending.remove();
                continue;
            }
            nearest.add(new PendingSection(key, visible, centre.distanceToSqr(camera.x(), camera.y(), camera.z())));
            if (nearest.size() > QUEUED_SECTIONS) nearest.poll();
        }
        List<PendingSection> order = new ArrayList<>(nearest);
        order.sort(PendingSection.MESHING_ORDER);
        for (PendingSection section : order) {
            meshPending.remove(section.key());
            meshQueue.add(SectionPos.of(section.key()));
        }
        startQueuedMeshing();
    }

    private void startQueuedMeshing() {
        while (!closed && !meshQueue.isEmpty()) {
            SectionBufferBuilderPack pack = SectionMeshing.takePack();
            if (pack == null) return;
            sectionsMeshing.incrementAndGet();
            SectionPos pos = meshQueue.poll();
            if (pos == null) {
                sectionsMeshing.decrementAndGet();
                SectionMeshing.returnPack(pack);
                return;
            }
            startMeshing(pos, camera, pack);
        }
    }

    private void startMeshing(SectionPos pos, Camera camera, SectionBufferBuilderPack pack) {
        long version = NEXT_MESH_VERSION.incrementAndGet();
        SectionMeshing.mesh(copies, pos, sortingFrom(camera, pos), pack).whenComplete((results, failure) -> {
            if (failure != null) {
                LOGGER.error("Meshing section {} failed", pos, failure);
                pack.discardAll();
                SectionMeshing.returnPack(pack);
                startQueuedMeshing();
            } else {
                meshed.add(new MeshedSection(pos, version, results, pack));
                scheduleUpload();
            }
            sectionsMeshing.decrementAndGet();
        });
    }

    private void markForMeshing(long section) {
        SectionCopies.SectionCopy copy = copies.section(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        if (copy != null && !copy.isAir()) {
            meshPending.add(section);
            return;
        }
        meshPending.remove(section);
        meshed.add(MeshedSection.empty(SectionPos.of(section), NEXT_MESH_VERSION.incrementAndGet()));
        scheduleUpload();
    }

    private void requestFrame(Consumer<Image> frames) {
        if (!framePending.compareAndSet(false, true)) {
            counters.frameDropped();
            return;
        }
        renderThread.execute(() -> {
            try {
                drawFrame(frames);
            } catch (RuntimeException e) {
                LOGGER.error("Drawing a level view frame failed", e);
                close();
            } finally {
                framePending.set(false);
            }
        });
    }

    private @Nullable LevelViewRenderer renderer() {
        if (closed) return null;
        if (renderer == null) renderer = new LevelViewRenderer(width, height);
        return renderer;
    }

    private void scheduleUpload() {
        if (uploadScheduled.compareAndSet(false, true)) renderThread.execute(this::uploadMeshedWithinBudget);
    }

    private void uploadMeshedWithinBudget() {
        uploadScheduled.set(false);
        if (!uploadMeshed(System.nanoTime() + UPLOAD_BUDGET_NANOS_PER_TASK)) scheduleUpload();
        startQueuedMeshing();
    }

    private boolean uploadMeshed(long deadlineNanos) {
        LevelViewRenderer renderer = renderer();
        MeshedSection section;
        while (System.nanoTime() < deadlineNanos && (section = meshed.poll()) != null) {
            try {
                if (renderer != null) renderer.upload(section);
            } finally {
                section.release();
            }
        }
        return meshed.isEmpty();
    }

    private boolean drawFrame(Consumer<Image> frames) {
        long start = System.nanoTime();
        LevelLighting lighting = this.lighting;
        LevelSky sky = this.sky;
        if (lighting == null || sky == null) return false;
        LevelViewRenderer renderer = renderer();
        if (renderer == null) return false;
        Camera camera = this.camera;
        Long2ObjectMap<SubLevelPlot> plots = plotOfColumn;
        if (level.isClientSide()) {
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
            plots = byColumn(SubLevelPlot.inLevel(level, partialTick));
            offerEntities(EntityMeshes.tessellate(level, camera, width, height, partialTick));
        }
        renderer.forgetSectionsOutside(SectionPos.of(BlockPos.containing(camera.x(), camera.y(), camera.z())), DISTANCE_IN_CHUNKS, plots);
        EntityMeshes entities = tessellatedEntities.getAndSet(null);
        if (entities != null) renderer.uploadEntities(entities);
        renderer.draw(camera, lighting, sky, plots, frames);
        counters.frameDrawn(System.nanoTime() - start);
        return true;
    }

    private static Long2ObjectMap<SubLevelPlot> byColumn(List<SubLevelPlot> plots) {
        Long2ObjectMap<SubLevelPlot> byColumn = new Long2ObjectOpenHashMap<>();
        for (SubLevelPlot plot : plots) for (long column : plot.columns()) byColumn.put(column, plot);
        return byColumn;
    }

    private void offerEntities(EntityMeshes entities) {
        EntityMeshes superseded = tessellatedEntities.getAndSet(entities);
        if (superseded != null) superseded.close();
        if (closed) {
            EntityMeshes unused = tessellatedEntities.getAndSet(null);
            if (unused != null) unused.close();
        }
    }

    private void drawOnlyFrame() {
        try {
            uploadMeshed(Long.MAX_VALUE);
            if (drawFrame(onlyFrame::complete)) renderer.deliverFinishedFrames(true);
        } catch (RuntimeException e) {
            onlyFrame.completeExceptionally(e);
        }
    }

    private void closeOnRenderThread() {
        uploadMeshed(Long.MAX_VALUE);
        EntityMeshes entities = tessellatedEntities.getAndSet(null);
        if (entities != null) entities.close();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }
}
