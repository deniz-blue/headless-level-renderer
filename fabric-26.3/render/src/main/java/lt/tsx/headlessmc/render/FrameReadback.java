package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Image;

final class FrameReadback implements AutoCloseable {
    private static final int BUFFERS = 3;
    private static final int BYTES_PER_PIXEL = 4;
    private static final ExecutorService DELIVERY = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("Level view frame delivery").daemon().factory());

    private final Deque<GpuBuffer> free = new ArrayDeque<>();
    private int inFlight;

    void startReading(GpuTexture colour, Consumer<Image> receiver) {
        int width = colour.getWidth(0);
        int height = colour.getHeight(0);
        deliverFinished(false);
        while (inFlight >= BUFFERS) deliverFinished(false);
        GpuBuffer buffer = free.poll();
        if (buffer == null) {
            buffer = RenderSystem.getDevice().createBuffer(
                () -> "Level view pixels", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) width * height * BYTES_PER_PIXEL
            );
        }
        GpuBuffer pixels = buffer;
        inFlight++;
        RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(colour, pixels, 0L, () -> {
            Image image;
            try (GpuBufferSlice.MappedView mapped = pixels.map(true, false)) {
                image = new Image(width, height, copyTopDownOpaque(mapped.data(), width, height));
            }
            free.add(pixels);
            inFlight--;
            DELIVERY.execute(() -> receiver.accept(image));
        }, 0);
    }

    void deliverFinished(boolean waitForAll) {
        RenderSystem.executePendingTasks();
        while (waitForAll && inFlight > 0) {
            Thread.onSpinWait();
            RenderSystem.executePendingTasks();
        }
    }

    private static byte[] copyTopDownOpaque(ByteBuffer bottomUp, int width, int height) {
        int row = width * BYTES_PER_PIXEL;
        byte[] rgba = new byte[height * row];
        for (int y = 0; y < height; y++) {
            int start = y * row;
            bottomUp.get((height - 1 - y) * row, rgba, start, row);
            for (int alpha = start + 3; alpha < start + row; alpha += BYTES_PER_PIXEL) rgba[alpha] = (byte) 0xFF;
        }
        return rgba;
    }

    @Override
    public void close() {
        deliverFinished(true);
        free.forEach(GpuBuffer::close);
        free.clear();
    }
}
