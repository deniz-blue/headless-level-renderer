package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.platform.NativeImage;
import lt.tsx.headlessmc.api.Image;

public final class NativeImages {
    private NativeImages() {
    }

    public static Image toImage(NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] rgba = new byte[width * height * 4];
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                rgba[at++] = (byte) abgr;
                rgba[at++] = (byte) (abgr >>> 8);
                rgba[at++] = (byte) (abgr >>> 16);
                rgba[at++] = (byte) (abgr >>> 24);
            }
        }
        return new Image(width, height, rgba);
    }
}
