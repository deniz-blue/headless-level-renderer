package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.platform.NativeImage;
import lt.tsx.headlessmc.api.Image;

public final class SaveFolderPictures {
    private static final int DISTANCE_IN_CHUNKS = 6;
    private static final float FOV = 70.0F;

    private SaveFolderPictures() {
    }

    public static Image render(SaveFolderLevel level, Camera camera, int width, int height) {
        try (HeadlessLevelRenderer renderer = new HeadlessLevelRenderer(width, height, DISTANCE_IN_CHUNKS, Math.max(1, Runtime.getRuntime().availableProcessors() / 2))) {
            renderer.view(level);
            renderer.camera(camera.x(), camera.y(), camera.z(), camera.yaw(), camera.pitch(), FOV);
            try (NativeImage image = renderer.render()) {
                return NativeImages.toImage(image);
            }
        }
    }
}
