package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.platform.NativeImage;
import lt.tsx.headlessmc.api.Image;

public final class LevelPictures {
    public static final int DISTANCE_IN_CHUNKS = 6;
    public static final float FIELD_OF_VIEW = 70.0F;

    private LevelPictures() {
    }

    public static Image render(ChunkSectionsLevel level, Camera camera, int width, int height) {
        try (HeadlessLevelRenderer renderer = new HeadlessLevelRenderer(width, height, DISTANCE_IN_CHUNKS, Math.max(1, Runtime.getRuntime().availableProcessors() / 2))) {
            renderer.view(level);
            renderer.camera(camera.x(), camera.y(), camera.z(), camera.yaw(), camera.pitch(), FIELD_OF_VIEW);
            try (NativeImage image = renderer.render()) {
                return NativeImages.toImage(image);
            }
        }
    }
}
