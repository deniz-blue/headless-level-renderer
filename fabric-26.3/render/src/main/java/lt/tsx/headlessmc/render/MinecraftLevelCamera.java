package lt.tsx.headlessmc.render;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongSet;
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
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.FrameStatistics;
import lt.tsx.headlessmc.api.FrameStatisticsCounter;
import lt.tsx.headlessmc.api.LevelCamera;
import lt.tsx.headlessmc.api.LevelViewOptions;
import lt.tsx.headlessmc.api.RenderedFrame;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public final class MinecraftLevelCamera implements LevelCamera {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final ScheduledExecutorService FRAME_CLOCK = Executors.newSingleThreadScheduledExecutor(
        Thread.ofPlatform().name("Level camera frame clock").daemon().factory()
    );
    private static volatile long lastServerTickEndNanos;

    private final MinecraftLevelView view;
    private final int width;
    private final int height;
    private final LevelViewOptions options;
    private final Queue<PendingFrame> pendingFrames = new ConcurrentLinkedQueue<>();
    private final List<PendingFrame> framesBeingCopiedFor = new ArrayList<>();
    private final AtomicBoolean streamFramePending = new AtomicBoolean();
    private final AtomicBoolean streamEntitiesRequested = new AtomicBoolean();
    private final FrameStatisticsCounter counters = new FrameStatisticsCounter();
    private volatile CameraPose pose;
    private volatile @Nullable LevelEnvironment environment;
    private volatile ExtractedEntities streamEntities = ExtractedEntities.none();
    private volatile @Nullable ScheduledFuture<?> stream;
    private volatile boolean closed;

    private @Nullable LevelCameraRenderer renderer;

    private static final class PendingFrame {
        private final CameraPose pose;
        private final CompletableFuture<RenderedFrame> frame = new CompletableFuture<>();
        private boolean drawRequested;

        private PendingFrame(CameraPose pose) {
            this.pose = pose;
        }
    }

    MinecraftLevelCamera(MinecraftLevelView view, CameraPose pose, int width, int height, LevelViewOptions options) {
        if (width < 1 || width > MAX_SIZE || height < 1 || height > MAX_SIZE) throw new IllegalArgumentException("camera size must be within 1..4096");
        this.view = view;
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
        stream = FRAME_CLOCK.scheduleAtFixedRate(() -> requestStreamFrame(frames), 0, 1_000_000_000L / framesPerSecond, TimeUnit.NANOSECONDS);
    }

    @Override
    public synchronized void stopStreaming() {
        ScheduledFuture<?> stopped = stream;
        if (stopped == null) return;
        stream = null;
        stopped.cancel(false);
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
        pendingFrames.forEach(pending -> pending.frame.completeExceptionally(new IllegalStateException(reasonForPendingFrames)));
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

    void tick(LongSet awaitedColumns) {
        environment = LevelEnvironment.of(view.level(), pose, options);
        for (PendingFrame pending : framesBeingCopiedFor) {
            if (view.isReadyFor(new Viewpoint(pending.pose, width, height, options, false, true), awaitedColumns)) requestDraw(pending);
        }
    }

    static void serverTicked() {
        lastServerTickEndNanos = System.nanoTime();
    }

    private void requestDraw(PendingFrame pending) {
        pending.drawRequested = true;
        LevelEnvironment environment = LevelEnvironment.of(view.level(), pending.pose, options);
        ExtractedEntities entities = extractEntities(pending.pose, 1.0F);
        view.renderThread().execute(() -> drawPending(pending, environment, entities));
    }

    private ExtractedEntities extractEntities(CameraPose from, float partialTick) {
        return ExtractedEntities.extract(view.columns(), from, width, height, options, partialTick);
    }

    private void drawPending(PendingFrame pending, LevelEnvironment environment, ExtractedEntities entities) {
        try {
            SectionMeshes meshes = view.meshes(options.smoothLighting());
            meshes.uploadAll();
            if (draw(pending.pose, environment, entities, meshes, pending.frame::complete)) renderer.deliverFinishedFrames(true);
        } catch (RuntimeException e) {
            pending.frame.completeExceptionally(e);
        }
    }

    private void extractEntitiesForStream(MinecraftServer server) {
        long start = System.nanoTime();
        long startCpu = THREADS.getCurrentThreadCpuTime();
        try {
            if (closed || !LevelViews.renderThreadStarted()) return;
            float partialTick = Math.min(1.0F, (start - lastServerTickEndNanos) / (float) server.tickRateManager().nanosecondsPerTick());
            view.columns().readLevel(() -> streamEntities = extractEntities(pose, partialTick));
        } catch (RuntimeException e) {
            LOGGER.error("A level camera failed on the game thread", e);
            fail(e);
        } finally {
            streamEntitiesRequested.set(false);
            counters.gameThreadWorkedBetweenTicks(System.nanoTime() - start, THREADS.getCurrentThreadCpuTime() - startCpu);
        }
    }

    private void requestStreamFrame(Consumer<RenderedFrame> frames) {
        if (!streamFramePending.compareAndSet(false, true)) {
            counters.frameDropped();
            return;
        }
        if (streamEntitiesRequested.compareAndSet(false, true)) {
            MinecraftServer server = view.level().getServer();
            server.execute(() -> extractEntitiesForStream(server));
        }
        view.renderThread().execute(() -> {
            try {
                drawStreamFrame(frames);
            } catch (RuntimeException e) {
                LOGGER.error("Drawing a level camera frame failed", e);
                close();
            } finally {
                streamFramePending.set(false);
            }
        });
    }

    private void drawStreamFrame(Consumer<RenderedFrame> frames) {
        LevelEnvironment environment = this.environment;
        SectionMeshes meshes = view.meshes(options.smoothLighting());
        if (environment == null || meshes == null) return;
        draw(pose, environment, streamEntities, meshes, frames);
    }

    private @Nullable LevelCameraRenderer renderer() {
        if (closed) return null;
        if (renderer == null) renderer = new LevelCameraRenderer(width, height, options);
        return renderer;
    }

    private boolean draw(CameraPose pose, LevelEnvironment environment, ExtractedEntities entities, SectionMeshes meshes, Consumer<RenderedFrame> receiver) {
        long start = System.nanoTime();
        LevelCameraRenderer renderer = renderer();
        if (renderer == null) return false;
        Viewpoint viewpoint = new Viewpoint(pose, width, height, options, false, false);
        renderer.draw(viewpoint, environment, entities, meshes.uploaded(), image -> receiver.accept(new RenderedFrame(image)));
        counters.frameDrawn(System.nanoTime() - start);
        return true;
    }

    private void closeOnRenderThread() {
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }
}
