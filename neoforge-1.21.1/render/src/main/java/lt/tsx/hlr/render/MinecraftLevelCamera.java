package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.FrameStatistics;
import lt.tsx.hlr.api.FrameStatisticsCounter;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelViewOptions;
import lt.tsx.hlr.api.RenderedFrame;
import com.mojang.logging.LogUtils;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongPredicate;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

public final class MinecraftLevelCamera implements LevelCamera {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final ScheduledExecutorService FRAME_CLOCK = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().name("Level camera frame clock").daemon().factory()
    );
    private static volatile long lastServerTickEndNanos;
    private static volatile float serverEntitiesPartialTick = 1.0F;
    private static final long NANOS_PER_SERVER_TICK_FOR_FRAMES = 10_000_000;
    private static long nanosLeftForFramesThisServerTick;

    private final MinecraftLevelView view;
    private final Level level;
    private final int width;
    private final int height;
    private final LevelViewOptions options;
    private final Queue<PendingFrame> pendingFrames = new ConcurrentLinkedQueue<>();
    private final List<PendingFrame> framesBeingCopiedFor = new ArrayList<>();
    private final AtomicBoolean streamFramePending = new AtomicBoolean();
    private final AtomicBoolean serverEntitiesRequested = new AtomicBoolean();
    private final AtomicReference<EntityMeshes> streamEntities = new AtomicReference<>();
    private final ServerViewParticles streamParticles = new ServerViewParticles();
    private final FrameStatisticsCounter counters = new FrameStatisticsCounter();
    private volatile CameraPose pose;
    private volatile @Nullable LevelLighting lighting;
    private volatile @Nullable LevelSky sky;
    private volatile @Nullable Stream stream;
    private volatile boolean closed;

    private @Nullable LevelCameraRenderer renderer;

    private static final class PendingFrame {
        private final CameraPose pose;
        private final long requestedAt = SectionMeshes.nextVersion();
        private final CompletableFuture<RenderedFrame> frame = new CompletableFuture<>();
        private boolean drawRequested;
        private volatile @Nullable ServerFrameInput serverInput;

        private PendingFrame(CameraPose pose) {
            this.pose = pose;
        }
    }

    private static final class ServerFrameInput {
        private final LevelLighting lighting;
        private final LevelSky sky;
        private final ServerViewParticles particles;
        private final EntityMeshes.Tessellation entities;
        private boolean particlesReady;

        private ServerFrameInput(LevelLighting lighting, LevelSky sky, ServerViewParticles particles, EntityMeshes.Tessellation entities) {
            this.lighting = lighting;
            this.sky = sky;
            this.particles = particles;
            this.entities = entities;
        }
    }

    private record Stream(ScheduledFuture<?> clock) {
    }

    MinecraftLevelCamera(MinecraftLevelView view, CameraPose pose, int width, int height, LevelViewOptions options) {
        if (width < 1 || width > MAX_SIZE || height < 1 || height > MAX_SIZE) throw new IllegalArgumentException("camera size must be within 1..4096");
        this.view = view;
        this.level = view.level();
        this.pose = pose;
        this.width = width;
        this.height = height;
        this.options = options;
    }

    @Override
    public CameraPose pose() {
        return pose;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public LevelViewOptions options() {
        return options;
    }

    @Override
    public void moveTo(CameraPose pose) {
        this.pose = pose;
    }

    @Override
    public CompletableFuture<RenderedFrame> render() {
        PendingFrame pending = new PendingFrame(pose);
        pendingFrames.add(pending);
        pending.frame.whenComplete((frame, failure) -> pendingFrames.remove(pending));
        if (closed) pending.frame.completeExceptionally(new IllegalStateException("the camera is closed"));
        return pending.frame;
    }

    @Override
    public synchronized void startStreaming(int framesPerSecond, Consumer<RenderedFrame> frames) {
        if (framesPerSecond < 1 || framesPerSecond > 240) throw new IllegalArgumentException("frames per second must be within 1..240");
        if (closed) throw new IllegalStateException("the camera is closed");
        if (stream != null) throw new IllegalStateException("this camera is already streaming");
        if (level.isClientSide()) view.renderThread().execute(() -> LevelViews.clientStreamStarted(framesPerSecond));
        stream = new Stream(FRAME_CLOCK.scheduleAtFixedRate(() -> requestStreamFrame(frames), 0, 1_000_000_000L / framesPerSecond, TimeUnit.NANOSECONDS));
    }

    @Override
    public synchronized void stopStreaming() {
        Stream stopped = stream;
        if (stopped == null) return;
        stream = null;
        stopped.clock().cancel(false);
        if (level.isClientSide()) view.renderThread().execute(LevelViews::clientStreamStopped);
    }

    @Override
    public FrameStatistics takeStatistics() {
        return counters.takeStatistics();
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        close("the camera closed before its frame was drawn");
    }

    void close(String reasonForPendingFrames) {
        synchronized (this) {
            if (closed) return;
            closed = true;
            stopStreaming();
        }
        view.remove(this);
        pendingFrames.forEach(pending -> {
            ServerFrameInput input = pending.serverInput;
            if (input != null) input.entities.close();
            pending.frame.completeExceptionally(new IllegalStateException(reasonForPendingFrames));
        });
        view.renderThread().execute(this::closeOnRenderThread);
    }

    void fail(Throwable failure) {
        pendingFrames.forEach(pending -> pending.frame.completeExceptionally(failure));
        close();
    }

    void addViewpoints(List<Viewpoint> viewpoints) {
        viewpoints.add(new Viewpoint(pose, width, height, options, stream != null, false));
        framesBeingCopiedFor.clear();
        for (PendingFrame pending : pendingFrames) {
            viewpoints.add(new Viewpoint(pending.pose, width, height, options, false, true));
            if (!pending.drawRequested) framesBeingCopiedFor.add(pending);
        }
    }

    void gameTicked(long nanos, long cpuNanos) {
        counters.gameTicked(nanos, cpuNanos);
    }

    void tick(LongList awaitedColumns) {
        if (stream != null) {
            CameraPose pose = this.pose;
            lighting = LevelLighting.of(level, options.brightness());
            sky = LevelSky.of(level, pose, options.distanceInChunks());
            if (!level.isClientSide()) spendServerTickTime(nanos -> streamParticles.tickFor(nanos, view.columns(), pose, options.distanceInChunks()));
        }
        for (PendingFrame pending : framesBeingCopiedFor) {
            Viewpoint viewpoint = new Viewpoint(pending.pose, width, height, options, false, true);
            if (view.isReadyFor(viewpoint, pending.requestedAt, awaitedColumns)) requestDraw(pending);
        }
        if (!level.isClientSide()) prepareServerFrames();
    }

    private void requestDraw(PendingFrame pending) {
        pending.drawRequested = true;
        LevelLighting lighting = LevelLighting.of(level, options.brightness());
        LevelSky sky = LevelSky.of(level, pending.pose, options.distanceInChunks());
        if (level.isClientSide()) {
            view.renderThread().execute(() -> drawPending(pending, lighting, sky, ViewParticles.CLIENT, null));
            return;
        }
        pending.serverInput = new ServerFrameInput(
            lighting, sky, stream != null ? streamParticles : new ServerViewParticles(),
            new EntityMeshes.Tessellation(view.columns(), pending.pose, width, height, options, 1.0F, view.plots())
        );
    }

    private void prepareServerFrames() {
        for (PendingFrame pending : pendingFrames) {
            ServerFrameInput input = pending.serverInput;
            if (input == null) continue;
            if (!input.particlesReady) {
                input.particlesReady = input.particles.isWarm()
                    || spendServerTickTime(nanos -> input.particles.tickFor(nanos, view.columns(), pending.pose, options.distanceInChunks()));
            }
            if (!input.particlesReady) continue;
            spendServerTickTime(nanos -> {
                serverEntitiesPartialTick = 1.0F;
                EntityMeshes entities = input.entities.continueFor(nanos);
                if (entities == null) return false;
                pending.serverInput = null;
                view.renderThread().execute(() -> drawPending(pending, input.lighting, input.sky, input.particles, entities));
                return true;
            });
        }
    }

    private static boolean spendServerTickTime(LongPredicate work) {
        if (nanosLeftForFramesThisServerTick <= 0) return false;
        long start = System.nanoTime();
        boolean finished = work.test(nanosLeftForFramesThisServerTick);
        nanosLeftForFramesThisServerTick -= System.nanoTime() - start;
        return finished;
    }

    private void drawPending(PendingFrame pending, LevelLighting lighting, LevelSky sky, ViewParticles particles, @Nullable EntityMeshes entities) {
        try {
            SectionMeshes meshes = view.meshes(options.smoothLighting());
            meshes.uploadAll();
            boolean drawn = view.columns().readFromAnotherThread(() -> draw(pending.pose, lighting, sky, particles, entities, meshes, pending.frame::complete));
            if (drawn) renderer.deliverFinishedFrames(true);
            else if (entities != null) entities.close();
        } catch (RuntimeException | Error e) {
            pending.frame.completeExceptionally(e);
        }
    }

    public static float serverEntitiesPartialTick() {
        return serverEntitiesPartialTick;
    }

    static void serverTicked() {
        lastServerTickEndNanos = System.nanoTime();
        nanosLeftForFramesThisServerTick = NANOS_PER_SERVER_TICK_FOR_FRAMES;
    }

    private EntityMeshes tessellateServerEntities(CameraPose from, float partialTick) {
        serverEntitiesPartialTick = partialTick;
        return EntityMeshes.tessellate(view.columns(), from, width, height, options, partialTick, view.plots());
    }

    private void tessellateServerEntitiesForStream(MinecraftServer server) {
        long start = System.nanoTime();
        long startCpu = THREADS.getCurrentThreadCpuTime();
        try {
            if (closed || !LevelViews.serverRenderThreadReady()) return;
            float partialTick = Math.min(1.0F, (start - lastServerTickEndNanos) / (float) server.tickRateManager().nanosecondsPerTick());
            view.columns().readLevel(() -> offerStreamEntities(tessellateServerEntities(pose, partialTick)));
        } catch (RuntimeException | Error e) {
            LOGGER.error("A level camera failed on the game thread", e);
            fail(e);
        } finally {
            serverEntitiesRequested.set(false);
            counters.gameThreadWorkedBetweenTicks(System.nanoTime() - start, THREADS.getCurrentThreadCpuTime() - startCpu);
        }
    }

    private void requestStreamFrame(Consumer<RenderedFrame> frames) {
        if (!streamFramePending.compareAndSet(false, true)) {
            counters.frameDropped();
            return;
        }
        if (level instanceof ServerLevel server && serverEntitiesRequested.compareAndSet(false, true)) {
            server.getServer().execute(() -> tessellateServerEntitiesForStream(server.getServer()));
        }
        view.renderThread().execute(() -> {
            try {
                drawStreamFrame(frames);
            } catch (RuntimeException | Error e) {
                LOGGER.error("Drawing a level camera frame failed", e);
                close();
            } finally {
                streamFramePending.set(false);
            }
        });
    }

    private void drawStreamFrame(Consumer<RenderedFrame> frames) {
        LevelLighting lighting = this.lighting;
        LevelSky sky = this.sky;
        SectionMeshes meshes = view.meshes(options.smoothLighting());
        if (lighting == null || sky == null || meshes == null) return;
        ViewParticles particles = level.isClientSide() ? ViewParticles.CLIENT : streamParticles;
        EntityMeshes entities = streamEntities.getAndSet(null);
        boolean drawn = view.columns().readFromAnotherThread(() -> draw(pose, lighting, sky, particles, entities, meshes, frames));
        if (!drawn && entities != null) entities.close();
    }

    private @Nullable LevelCameraRenderer renderer() {
        if (closed) return null;
        if (renderer == null) renderer = new LevelCameraRenderer(width, height, options);
        return renderer;
    }

    private boolean draw(
        CameraPose pose, LevelLighting lighting, LevelSky sky, ViewParticles particles, @Nullable EntityMeshes serverEntities,
        SectionMeshes meshes, Consumer<RenderedFrame> receiver
    ) {
        long start = System.nanoTime();
        LevelCameraRenderer renderer = renderer();
        if (renderer == null) return false;
        SubLevelPlots plots = view.plots();
        EntityMeshes entities = serverEntities;
        if (level.isClientSide()) {
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
            plots = SubLevelPlots.of(SubLevelPlots.inLevel(level, partialTick));
            entities = EntityMeshes.tessellate(view.columns(), pose, width, height, options, partialTick, plots);
        }
        if (entities != null) renderer.uploadEntities(entities);
        Viewpoint viewpoint = new Viewpoint(pose, width, height, options, false, false);
        renderer.draw(viewpoint, lighting, sky, FarTerrain.of(level), plots, particles, meshes.uploaded(), image -> receiver.accept(new RenderedFrame(image)));
        counters.frameDrawn(System.nanoTime() - start);
        return true;
    }

    private void offerStreamEntities(EntityMeshes entities) {
        EntityMeshes superseded = streamEntities.getAndSet(entities);
        if (superseded != null) superseded.close();
        if (closed) {
            EntityMeshes unused = streamEntities.getAndSet(null);
            if (unused != null) unused.close();
        }
    }

    private void closeOnRenderThread() {
        EntityMeshes entities = streamEntities.getAndSet(null);
        if (entities != null) entities.close();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }
}
