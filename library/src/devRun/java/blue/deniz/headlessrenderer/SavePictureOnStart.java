package blue.deniz.headlessrenderer;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = HeadlessRenderer.MOD_ID, value = Dist.CLIENT)
public final class SavePictureOnStart {
    private static boolean done;

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        String save = System.getProperty("headlessrenderer.save", "");
        Minecraft minecraft = Minecraft.getInstance();
        if (done || save.isEmpty() || minecraft.getOverlay() != null || minecraft.screen == null) return;
        done = true;
        String[] camera = System.getProperty("headlessrenderer.camera", "0,100,0,0,30").split(",");
        Path out = Path.of(System.getProperty("headlessrenderer.out", "level.png"));
        try (HeadlessLevelRenderer renderer = new HeadlessLevelRenderer(1280, 720, 6, Runtime.getRuntime().availableProcessors() / 2)) {
            renderer.view(new SaveFolderLevel(Path.of(save)));
            renderer.camera(
                Double.parseDouble(camera[0]), Double.parseDouble(camera[1]), Double.parseDouble(camera[2]),
                Float.parseFloat(camera[3]), Float.parseFloat(camera[4]), 70.0F
            );
            try (NativeImage image = renderer.render()) {
                image.writeToFile(out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        minecraft.stop();
    }
}
