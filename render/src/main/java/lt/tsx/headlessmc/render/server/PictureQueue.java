package lt.tsx.headlessmc.render.server;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.ChunkSectionsLevel;
import lt.tsx.headlessmc.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

public final class PictureQueue {
    public static final PictureQueue SERVER = new PictureQueue();
    private static final int DISTANCE_IN_CHUNKS = 6;
    private static final float FOV = 70.0F;
    private static final long COPY_NANOS_PER_TICK = 5_000_000L;
    private static final int PICTURES_IN_FLIGHT = 8;
    private static final int MESHING_THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final int ENCODING_THREADS = 3;

    private final Deque<Request<?>> waiting = new ArrayDeque<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final ExecutorService encoding = Executors.newFixedThreadPool(
        ENCODING_THREADS, Thread.ofPlatform().name("Level picture encoding ", 1).daemon().factory()
    );
    private HeadlessClient client;
    private HeadlessLevelRenderer renderer;

    private record Request<T>(ServerLevel level, Camera camera, int width, int height, Function<NativeImage, T> consume, CompletableFuture<T> result) {
    }

    public <T> CompletableFuture<T> add(ServerLevel level, Camera camera, int width, int height, Function<NativeImage, T> consume) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("pictures are queued on the server thread");
        if (client == null) client = HeadlessClient.start(level.getServer().getServerDirectory());
        Request<T> request = new Request<>(level, camera, width, height, consume, new CompletableFuture<>());
        waiting.add(request);
        return request.result();
    }

    public void tick() {
        long deadline = System.nanoTime() + COPY_NANOS_PER_TICK;
        while (!waiting.isEmpty() && inFlight.get() < PICTURES_IN_FLIGHT && System.nanoTime() < deadline) {
            Request<?> request = waiting.peek();
            ChunkCopies copies = ChunkCopies.of(request.level());
            ChunkPos center = new ChunkPos(BlockPos.containing(request.camera().x(), request.camera().y(), request.camera().z()));
            if (!copies.refresh(center, DISTANCE_IN_CHUNKS + 1, deadline)) return;
            waiting.poll();
            inFlight.incrementAndGet();
            render(request, copies.view(center, DISTANCE_IN_CHUNKS + 1));
        }
    }

    private <T> void render(Request<T> request, ChunkSectionsLevel level) {
        client.submit(() -> {
            if (renderer == null) renderer = new HeadlessLevelRenderer(request.width(), request.height(), DISTANCE_IN_CHUNKS, MESHING_THREADS);
            renderer.resize(request.width(), request.height());
            renderer.view(level);
            Camera camera = request.camera();
            renderer.camera(camera.x(), camera.y(), camera.z(), camera.yaw(), camera.pitch(), FOV);
            return renderer.render();
        }).thenApplyAsync(image -> {
            try (image) {
                return request.consume().apply(image);
            }
        }, encoding).whenComplete((value, failure) -> {
            inFlight.decrementAndGet();
            if (failure != null) request.result().completeExceptionally(failure);
            else request.result().complete(value);
        });
    }
}
