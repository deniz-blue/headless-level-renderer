package lt.tsx.headlessmc.render.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.ChunkSectionsLevel;
import lt.tsx.headlessmc.render.LevelPictures;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

public final class ClientPictures {
    private static final List<Request> WAITING = new ArrayList<>();

    private record Request(ClientLevel level, Camera camera, int width, int height, CompletableFuture<Image> result) {
    }

    private ClientPictures() {
    }

    public static CompletableFuture<Image> afterNextTick(ClientLevel level, Camera camera, int width, int height) {
        RenderSystem.assertOnRenderThread();
        Request request = new Request(level, camera, width, height, new CompletableFuture<>());
        WAITING.add(request);
        return request.result();
    }

    public static void renderWaiting() {
        List<Request> requests = List.copyOf(WAITING);
        WAITING.clear();
        for (Request request : requests) {
            try {
                request.result().complete(LevelPictures.render(loadedChunks(request.level(), request.camera()), request.camera(), request.width(), request.height()));
            } catch (RuntimeException e) {
                request.result().completeExceptionally(e);
            }
        }
    }

    private static ChunkSectionsLevel loadedChunks(ClientLevel level, Camera camera) {
        ChunkPos center = new ChunkPos(BlockPos.containing(camera.x(), camera.y(), camera.z()));
        return ChunkSectionsLevel.around(center, LevelPictures.DISTANCE_IN_CHUNKS + 1, chunk -> {
            LevelChunk loaded = level.getChunkSource().getChunk(chunk.x, chunk.z, false);
            return loaded == null ? null : ChunkSectionsLevel.copySections(loaded);
        });
    }
}
