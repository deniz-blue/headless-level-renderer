package lt.tsx.headlessmc.render.server;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.ChunkSectionsLevel;
import lt.tsx.headlessmc.render.HeadlessLevelRenderer;
import lt.tsx.headlessmc.render.LevelPictures;
import lt.tsx.headlessmc.render.NativeImages;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

public final class PictureQueue {
    public static final PictureQueue SERVER = new PictureQueue();
    private static final long COPY_NANOS_PER_TICK = 5_000_000L;
    private static final int PICTURES_IN_FLIGHT = 8;
    private static final int MESHING_THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);

    private final Deque<Request> waiting = new ArrayDeque<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private HeadlessClient client;
    private HeadlessLevelRenderer renderer;

    private record Request(ServerLevel level, Camera camera, int width, int height, CompletableFuture<Image> result) {
    }

    public CompletableFuture<Image> add(ServerLevel level, Camera camera, int width, int height) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("pictures are queued on the server thread");
        if (client == null) client = HeadlessClient.start(level.getServer().getServerDirectory());
        Request request = new Request(level, camera, width, height, new CompletableFuture<>());
        waiting.add(request);
        return request.result();
    }

    public void tick() {
        long deadline = System.nanoTime() + COPY_NANOS_PER_TICK;
        while (!waiting.isEmpty() && inFlight.get() < PICTURES_IN_FLIGHT && System.nanoTime() < deadline) {
            Request request = waiting.peek();
            ChunkCopies copies = ChunkCopies.of(request.level());
            ChunkPos center = new ChunkPos(BlockPos.containing(request.camera().x(), request.camera().y(), request.camera().z()));
            if (!copies.refresh(center, LevelPictures.DISTANCE_IN_CHUNKS + 1, deadline)) return;
            waiting.poll();
            inFlight.incrementAndGet();
            render(request, copies.view(center, LevelPictures.DISTANCE_IN_CHUNKS + 1));
        }
    }

    private void render(Request request, ChunkSectionsLevel level) {
        client.submit(() -> {
            if (renderer == null) renderer = new HeadlessLevelRenderer(request.width(), request.height(), LevelPictures.DISTANCE_IN_CHUNKS, MESHING_THREADS);
            renderer.resize(request.width(), request.height());
            renderer.view(level);
            Camera camera = request.camera();
            renderer.camera(camera.x(), camera.y(), camera.z(), camera.yaw(), camera.pitch(), LevelPictures.FIELD_OF_VIEW);
            try (NativeImage image = renderer.render()) {
                return NativeImages.toImage(image);
            }
        }).whenComplete((value, failure) -> {
            inFlight.decrementAndGet();
            if (failure != null) request.result().completeExceptionally(failure);
            else request.result().complete(value);
        });
    }
}
