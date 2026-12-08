package lt.tsx.headlessmc.api;

public record RenderedFrame(Image pixels) {
    public int width() {
        return pixels.width();
    }

    public int height() {
        return pixels.height();
    }
}
