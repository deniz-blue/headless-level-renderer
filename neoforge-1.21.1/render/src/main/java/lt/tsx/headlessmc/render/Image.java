package lt.tsx.headlessmc.render;

public record Image(int width, int height, byte[] rgba) {
    public Image {
        if (width < 1 || height < 1) throw new IllegalArgumentException("an image is at least 1x1, not " + width + "x" + height);
        if (rgba.length != width * height * 4) throw new IllegalArgumentException("a " + width + "x" + height + " image has " + width * height * 4 + " RGBA bytes, not " + rgba.length);
    }
}
