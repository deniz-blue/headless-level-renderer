package lt.tsx.headlessmc.render.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.HeadlessLevelRenderer;
import lt.tsx.headlessmc.render.LevelAreaCopy;
import lt.tsx.headlessmc.render.LevelLighting;
import lt.tsx.headlessmc.render.LevelSky;
import lt.tsx.headlessmc.render.NativeImages;
import lt.tsx.headlessmc.render.SectionMeshes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;

public final class ClientPictures {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Request> WAITING = new ArrayList<>();
    private static HeadlessLevelRenderer renderer;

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
            long start = System.nanoTime();
            CompletableFuture<SectionMeshes> meshes;
            try {
                LevelLighting lighting = LevelLighting.of(request.level());
                Camera camera = request.camera();
                LevelAreaCopy copy = LevelAreaCopy.of(request.level(), BlockPos.containing(camera.x(), camera.y(), camera.z()), lighting);
                meshes = SectionMeshes.compile(copy, lighting, LevelSky.of(request.level(), request.camera()), camera, request.width(), request.height());
            } catch (RuntimeException e) {
                request.result().completeExceptionally(e);
                continue;
            }
            long clientThreadNanos = System.nanoTime() - start;
            meshes.thenApplyAsync(ClientPictures::draw, Minecraft.getInstance()).whenComplete((image, failure) -> {
                LOGGER.info("Picture took {} ms on the client thread before drawing, {} ms in all", clientThreadNanos / 1_000_000, (System.nanoTime() - start) / 1_000_000);
                if (failure != null) request.result().completeExceptionally(failure);
                else request.result().complete(image);
            });
        }
    }

    private static Image draw(SectionMeshes meshes) {
        try (meshes) {
            long start = System.nanoTime();
            if (renderer == null) renderer = new HeadlessLevelRenderer();
            try (NativeImage image = renderer.draw(meshes)) {
                Image picture = NativeImages.toImage(image);
                LOGGER.info("Picture drawn on the client thread in {} ms", (System.nanoTime() - start) / 1_000_000);
                return picture;
            }
        }
    }
}
