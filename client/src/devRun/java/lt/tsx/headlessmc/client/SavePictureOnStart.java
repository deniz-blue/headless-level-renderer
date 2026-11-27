package lt.tsx.headlessmc.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Optional;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.render.Camera;
import lt.tsx.headlessmc.render.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = HeadlessMcClient.MOD_ID, value = Dist.CLIENT)
public final class SavePictureOnStart {
    private static boolean done;

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        String save = System.getProperty("headlessmc.save", "");
        Minecraft minecraft = Minecraft.getInstance();
        if (done || save.isEmpty() || minecraft.getOverlay() != null || minecraft.screen == null) return;
        done = true;
        String[] camera = System.getProperty("headlessmc.camera", "0,100,0,0,30").split(",");
        Path out = Path.of(System.getProperty("headlessmc.out", "level.png"));
        SaveFolderSession session = new SaveFolderSession(Path.of(save), HeadlessMcClient.handlers());
        Picture picture = new Picture(Optional.of(new Camera(
            Double.parseDouble(camera[0]), Double.parseDouble(camera[1]), Double.parseDouble(camera[2]),
            Float.parseFloat(camera[3]), Float.parseFloat(camera[4])
        )), 1280, 720);
        Thread reader = new Thread(() -> {
            try {
                write(session.read(picture), out);
            } finally {
                session.close();
                minecraft.execute(minecraft::stop);
            }
        }, "Save folder picture");
        reader.setDaemon(true);
        reader.start();
    }

    private static void write(Image image, Path out) {
        try (NativeImage pixels = new NativeImage(image.width(), image.height(), false)) {
            byte[] rgba = image.rgba();
            for (int y = 0; y < image.height(); y++) {
                for (int x = 0; x < image.width(); x++) {
                    int at = (y * image.width() + x) * 4;
                    pixels.setPixelRGBA(x, y, (rgba[at] & 0xFF) | (rgba[at + 1] & 0xFF) << 8 | (rgba[at + 2] & 0xFF) << 16 | (rgba[at + 3] & 0xFF) << 24);
                }
            }
            pixels.writeToFile(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
