package lt.tsx.headlessmc.render.server;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.HeadlessLevelRenderer;
import lt.tsx.headlessmc.render.LevelAreaCopy;
import lt.tsx.headlessmc.render.LevelLighting;
import lt.tsx.headlessmc.render.LevelSky;
import lt.tsx.headlessmc.render.NativeImages;
import lt.tsx.headlessmc.render.SectionMeshes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

public final class PictureQueue {
    public static final PictureQueue SERVER = new PictureQueue();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TicketType<Integer> PICTURE_TICKET = TicketType.create("headlessmc_picture", Integer::compareTo);

    private final Deque<Request> waiting = new ArrayDeque<>();
    private volatile boolean pictureInFlight;
    private HeadlessClient client;
    private HeadlessLevelRenderer renderer;
    private int nextTicket;

    private record Request(ServerLevel level, Camera camera, BlockPos center, int ticket, int width, int height, CompletableFuture<Image> result) {
        private boolean chunksLoaded() {
            ChunkPos chunk = new ChunkPos(center);
            for (int x = chunk.x - LevelAreaCopy.CHUNK_RADIUS; x <= chunk.x + LevelAreaCopy.CHUNK_RADIUS; x++) {
                for (int z = chunk.z - LevelAreaCopy.CHUNK_RADIUS; z <= chunk.z + LevelAreaCopy.CHUNK_RADIUS; z++) {
                    if (level.getChunkSource().getChunkNow(x, z) == null) return false;
                }
            }
            return true;
        }

        private void releaseChunks() {
            level.getChunkSource().removeRegionTicket(PICTURE_TICKET, new ChunkPos(center), LevelAreaCopy.CHUNK_RADIUS, ticket);
        }
    }

    public CompletableFuture<Image> add(ServerLevel level, Camera camera, int width, int height) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("pictures are queued on the server thread");
        if (client == null) client = HeadlessClient.start(level.getServer().getServerDirectory());
        BlockPos center = BlockPos.containing(camera.x(), camera.y(), camera.z());
        Request request = new Request(level, camera, center, nextTicket++, width, height, new CompletableFuture<>());
        level.getChunkSource().addRegionTicket(PICTURE_TICKET, new ChunkPos(center), LevelAreaCopy.CHUNK_RADIUS, request.ticket());
        waiting.add(request);
        return request.result();
    }

    public void tick() {
        if (waiting.isEmpty() || pictureInFlight || !client.isStarted() || !waiting.peek().chunksLoaded()) return;
        Request request = waiting.poll();
        long start = System.nanoTime();
        CompletableFuture<SectionMeshes> meshes;
        try {
            LevelLighting lighting = LevelLighting.of(request.level());
            LevelAreaCopy copy = LevelAreaCopy.of(request.level(), request.center(), lighting);
            meshes = SectionMeshes.compile(copy, lighting, LevelSky.of(request.level(), request.camera()), request.camera(), request.width(), request.height());
        } catch (RuntimeException e) {
            request.result().completeExceptionally(e);
            return;
        } finally {
            request.releaseChunks();
        }
        long serverThreadNanos = System.nanoTime() - start;
        pictureInFlight = true;
        meshes.thenCompose(compiled -> client.submit(() -> {
            try (compiled) {
                if (renderer == null) renderer = new HeadlessLevelRenderer();
                try (NativeImage image = renderer.draw(compiled)) {
                    return NativeImages.toImage(image);
                }
            }
        })).whenComplete((image, failure) -> {
            pictureInFlight = false;
            LOGGER.info("Picture took {} ms on the server thread, {} ms in all", serverThreadNanos / 1_000_000, (System.nanoTime() - start) / 1_000_000);
            if (failure != null) request.result().completeExceptionally(failure);
            else request.result().complete(image);
        });
    }
}
