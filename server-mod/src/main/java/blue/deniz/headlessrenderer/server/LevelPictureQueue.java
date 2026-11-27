package blue.deniz.headlessrenderer.server;

import blue.deniz.headlessrenderer.ChunkSectionsLevel;
import blue.deniz.headlessrenderer.HeadlessLevelRenderer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class LevelPictureQueue {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int DISTANCE_IN_CHUNKS = 6;
    private static final float FOV = 70.0F;
    private static final long COPY_NANOS_PER_TICK = 5_000_000L;
    private static final int PICTURES_IN_FLIGHT = 8;
    private static final int MESHING_THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    private static final int ENCODING_THREADS = 3;

    private final Deque<Picture> waiting = new ArrayDeque<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final ExecutorService encoding = Executors.newFixedThreadPool(
        ENCODING_THREADS, Thread.ofPlatform().name("Level picture encoding ", 1).daemon().factory()
    );
    private HeadlessClient client;
    private HeadlessLevelRenderer renderer;

    public record Picture(ServerLevel level, Vec3 position, float yaw, float pitch, int width, int height, Path file, Batch batch) {
    }

    public record Batch(String name, int size, long queuedNanos, AtomicInteger finished, AtomicInteger failed, CompletableFuture<Batch> done) {
        public Batch(String name, int size) {
            this(name, size, System.nanoTime(), new AtomicInteger(), new AtomicInteger(), new CompletableFuture<>());
        }
    }

    public void add(MinecraftServer server, Collection<Picture> pictures) {
        if (client == null) client = HeadlessClient.start(server.getServerDirectory());
        waiting.addAll(pictures);
    }

    public void tick() {
        long deadline = System.nanoTime() + COPY_NANOS_PER_TICK;
        while (!waiting.isEmpty() && inFlight.get() < PICTURES_IN_FLIGHT && System.nanoTime() < deadline) {
            Picture picture = waiting.peek();
            ChunkCopies copies = ChunkCopies.of(picture.level());
            ChunkPos center = new ChunkPos(BlockPos.containing(picture.position()));
            if (!copies.refresh(center, DISTANCE_IN_CHUNKS + 1, deadline)) return;
            waiting.poll();
            inFlight.incrementAndGet();
            render(picture, copies.view(center, DISTANCE_IN_CHUNKS + 1));
        }
    }

    private void render(Picture picture, ChunkSectionsLevel level) {
        client.submit(() -> {
            if (renderer == null) renderer = new HeadlessLevelRenderer(picture.width(), picture.height(), DISTANCE_IN_CHUNKS, MESHING_THREADS);
            renderer.resize(picture.width(), picture.height());
            renderer.view(level);
            renderer.camera(picture.position().x, picture.position().y, picture.position().z, picture.yaw(), picture.pitch(), FOV);
            return renderer.render();
        }).thenAcceptAsync(image -> write(image, picture.file()), encoding).whenComplete((ignored, failure) -> {
            inFlight.decrementAndGet();
            if (failure != null) {
                picture.batch().failed().incrementAndGet();
                LOGGER.error("Level picture {} failed", picture.file(), failure);
            }
            finished(picture.batch());
        });
    }

    private static void write(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            Path unfinished = file.resolveSibling(file.getFileName() + ".part");
            image.writeToFile(unfinished);
            Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void finished(Batch batch) {
        if (batch.finished().incrementAndGet() < batch.size()) return;
        LOGGER.info(
            "Level pictures {} done: {} written, {} failed, {} ms after queueing",
            batch.name(), batch.size() - batch.failed().get(), batch.failed().get(), (System.nanoTime() - batch.queuedNanos()) / 1_000_000
        );
        batch.done().complete(batch);
    }
}
