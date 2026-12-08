package lt.tsx.headlessmc.api;

import java.nio.ByteBuffer;

public record Image(int width, int height, byte[] rgba) {
    public Image {
        if (width < 1 || height < 1) throw new IllegalArgumentException("an image is at least 1x1, not " + width + "x" + height);
        if (rgba.length != width * height * 4) throw new IllegalArgumentException("a " + width + "x" + height + " image has " + width * height * 4 + " RGBA bytes, not " + rgba.length);
    }

    public static Image opaqueFromBottomUpRows(int width, int height, ByteBuffer rgba) {
        int row = width * 4;
        byte[] topDown = new byte[height * row];
        for (int y = 0; y < height; y++) {
            int start = y * row;
            rgba.get((height - 1 - y) * row, topDown, start, row);
            for (int alpha = start + 3; alpha < start + row; alpha += 4) topDown[alpha] = (byte) 0xFF;
        }
        return new Image(width, height, topDown);
    }
}
