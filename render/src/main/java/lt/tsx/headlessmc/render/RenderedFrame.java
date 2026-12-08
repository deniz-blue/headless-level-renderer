package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.Image;

public final class RenderedFrame {
    private final Image pixels;

    RenderedFrame(Image pixels) {
        this.pixels = pixels;
    }

    public int width() {
        return pixels.width();
    }

    public int height() {
        return pixels.height();
    }

    public Image pixels() {
        return pixels;
    }
}
