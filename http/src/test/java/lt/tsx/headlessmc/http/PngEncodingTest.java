package lt.tsx.headlessmc.http;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import lt.tsx.headlessmc.render.Image;
import org.junit.jupiter.api.Test;

class PngEncodingTest {
    @Test
    void decodesToTheSamePixels() throws IOException {
        byte[] rgba = {
            (byte) 255, 0, 0, (byte) 255, 0, (byte) 255, 0, (byte) 255, 0, 0, (byte) 255, (byte) 128,
            1, 2, 3, 4, (byte) 200, (byte) 100, 50, (byte) 255, 0, 0, 0, 0
        };
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(PngEncoding.encode(new Image(3, 2, rgba))));
        assertEquals(3, decoded.getWidth());
        assertEquals(2, decoded.getHeight());
        for (int y = 0; y < 2; y++) {
            for (int x = 0; x < 3; x++) {
                int at = (y * 3 + x) * 4;
                int expected = (rgba[at + 3] & 0xFF) << 24 | (rgba[at] & 0xFF) << 16 | (rgba[at + 1] & 0xFF) << 8 | rgba[at + 2] & 0xFF;
                assertEquals(expected, decoded.getRGB(x, y), "pixel " + x + "," + y);
            }
        }
    }
}
