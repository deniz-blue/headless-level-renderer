package blue.deniz.headlessrenderer;

import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.openal.SOFTOutputLimiter;
import org.lwjgl.system.MemoryStack;

public final class SoundCapture {
    public static final int SAMPLE_RATE = 48000;
    public static final int CHANNELS = 2;

    private static long device;

    private SoundCapture() {
    }

    public static synchronized void start() {
        RenderSystem.assertOnRenderThread();
        if (device != 0L) return;
        device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((CharSequence) null);
        if (device == 0L) throw new IllegalStateException("OpenAL Soft did not open a loopback device");
        Minecraft.getInstance().getSoundManager().soundEngine.reload();
    }

    public static synchronized void stop() {
        RenderSystem.assertOnRenderThread();
        if (device == 0L) return;
        long closing = device;
        device = 0L;
        Minecraft.getInstance().getSoundManager().soundEngine.reload();
        ALC10.alcCloseDevice(closing);
    }

    public static synchronized boolean isStarted() {
        return device != 0L;
    }

    public static synchronized void read(ShortBuffer interleavedSamples) {
        if (device == 0L) throw new IllegalStateException("sound capture is not started");
        SOFTLoopback.alcRenderSamplesSOFT(device, interleavedSamples, interleavedSamples.remaining() / CHANNELS);
    }

    public static synchronized long loopbackDevice() {
        if (device == 0L) throw new IllegalStateException("sound capture is not started");
        return device;
    }

    public static synchronized long createLoopbackContext() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer attributes = stack.ints(
                SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                ALC10.ALC_FREQUENCY, SAMPLE_RATE,
                SOFTOutputLimiter.ALC_OUTPUT_LIMITER_SOFT, ALC10.ALC_TRUE,
                0
            );
            return ALC10.alcCreateContext(loopbackDevice(), attributes);
        }
    }
}
