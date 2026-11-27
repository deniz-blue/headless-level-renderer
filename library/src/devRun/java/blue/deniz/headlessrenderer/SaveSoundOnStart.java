package blue.deniz.headlessrenderer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.Musics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = HeadlessRenderer.MOD_ID, value = Dist.CLIENT)
public final class SaveSoundOnStart {
    private static final int SECONDS = 20;
    private static final int READS_PER_SECOND = 50;
    private static final int BYTES_PER_SAMPLE = 2;
    private static final int WAV_HEADER_BYTES = 44;
    private static boolean done;

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        String out = System.getProperty("headlessrenderer.soundOut", "");
        Minecraft minecraft = Minecraft.getInstance();
        if (done || out.isEmpty() || minecraft.getOverlay() != null || minecraft.screen == null) return;
        done = true;
        SoundCapture.start();
        minecraft.getMusicManager().startPlaying(Musics.MENU);
        Thread recorder = new Thread(() -> {
            writeWav(Path.of(out), recordInRealTime());
            minecraft.execute(minecraft::stop);
        }, "Sound capture recorder");
        recorder.setDaemon(true);
        recorder.start();
    }

    private static ByteBuffer recordInRealTime() {
        int framesPerRead = SoundCapture.SAMPLE_RATE / READS_PER_SECOND;
        ByteBuffer pcm = ByteBuffer.allocate(SECONDS * SoundCapture.SAMPLE_RATE * SoundCapture.CHANNELS * BYTES_PER_SAMPLE)
            .order(ByteOrder.LITTLE_ENDIAN);
        ShortBuffer chunk = ByteBuffer.allocateDirect(framesPerRead * SoundCapture.CHANNELS * BYTES_PER_SAMPLE)
            .order(ByteOrder.nativeOrder()).asShortBuffer();
        long start = System.nanoTime();
        for (int read = 0; read < SECONDS * READS_PER_SECOND; read++) {
            long due = start + TimeUnit.SECONDS.toNanos(read) / READS_PER_SECOND;
            long wait = due - System.nanoTime();
            if (wait > 0) sleep(wait);
            chunk.clear();
            SoundCapture.read(chunk);
            while (chunk.hasRemaining()) pcm.putShort(chunk.get());
        }
        return pcm.flip();
    }

    private static void writeWav(Path out, ByteBuffer pcm) {
        int blockAlign = SoundCapture.CHANNELS * BYTES_PER_SAMPLE;
        ByteBuffer header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".getBytes()).putInt(WAV_HEADER_BYTES - 8 + pcm.remaining()).put("WAVE".getBytes())
            .put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) SoundCapture.CHANNELS)
            .putInt(SoundCapture.SAMPLE_RATE).putInt(SoundCapture.SAMPLE_RATE * blockAlign)
            .putShort((short) blockAlign).putShort((short) (BYTES_PER_SAMPLE * 8))
            .put("data".getBytes()).putInt(pcm.remaining())
            .flip();
        try (FileChannel file = FileChannel.open(out, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            file.write(new ByteBuffer[] {header, pcm});
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void sleep(long nanos) {
        try {
            TimeUnit.NANOSECONDS.sleep(nanos);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
