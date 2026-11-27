package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Image;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

final class FrameReadback implements AutoCloseable {
    private static final int BUFFERS = 3;
    private static final int BYTES_PER_PIXEL = 4;
    private static final long WAIT_STEP_NANOS = 1_000_000;
    private static final ExecutorService DELIVERY = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("Level view frame delivery").daemon().factory());

    private final Deque<PixelBuffer> free = new ArrayDeque<>();
    private final Deque<PixelBuffer> reading = new ArrayDeque<>();

    private static final class PixelBuffer {
        private final int id = GL15.glGenBuffers();
        private int capacity;
        private int width;
        private int height;
        private long fence;
        private Consumer<Image> receiver;
    }

    FrameReadback() {
        RenderSystem.assertOnRenderThread();
        for (int i = 0; i < BUFFERS; i++) free.add(new PixelBuffer());
    }

    void startReading(RenderTarget target, Consumer<Image> receiver) {
        deliverFinished(false);
        if (free.isEmpty()) deliverOldest();
        PixelBuffer buffer = free.poll();
        int size = target.width * target.height * BYTES_PER_PIXEL;
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer.id);
        if (buffer.capacity != size) {
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
            buffer.capacity = size;
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, BYTES_PER_PIXEL);
        GL11.glReadPixels(0, 0, target.width, target.height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        buffer.fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL11.glFlush();
        buffer.width = target.width;
        buffer.height = target.height;
        buffer.receiver = receiver;
        reading.add(buffer);
    }

    void deliverFinished(boolean waitForAll) {
        while (!reading.isEmpty()) {
            if (!waitForAll && !isReady(reading.peek(), 0L)) return;
            deliverOldest();
        }
    }

    private void deliverOldest() {
        PixelBuffer buffer = reading.poll();
        while (!isReady(buffer, WAIT_STEP_NANOS)) Thread.onSpinWait();
        GL32.glDeleteSync(buffer.fence);
        byte[] bottomUp = new byte[buffer.capacity];
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer.id);
        ByteBuffer mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, buffer.capacity, GL30.GL_MAP_READ_BIT);
        if (mapped == null) throw new IllegalStateException("could not map a pixel buffer for reading");
        mapped.get(bottomUp);
        GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        int width = buffer.width;
        int height = buffer.height;
        Consumer<Image> receiver = buffer.receiver;
        buffer.receiver = null;
        free.add(buffer);
        DELIVERY.execute(() -> receiver.accept(topDownOpaque(bottomUp, width, height)));
    }

    private static boolean isReady(PixelBuffer buffer, long timeoutNanos) {
        int status = GL32.glClientWaitSync(buffer.fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, timeoutNanos);
        if (status == GL32.GL_WAIT_FAILED) throw new IllegalStateException("waiting for a frame's pixels failed");
        return status == GL32.GL_ALREADY_SIGNALED || status == GL32.GL_CONDITION_SATISFIED;
    }

    private static Image topDownOpaque(byte[] bottomUp, int width, int height) {
        int row = width * BYTES_PER_PIXEL;
        byte[] rgba = new byte[bottomUp.length];
        for (int y = 0; y < height; y++) System.arraycopy(bottomUp, (height - 1 - y) * row, rgba, y * row, row);
        for (int alpha = 3; alpha < rgba.length; alpha += BYTES_PER_PIXEL) rgba[alpha] = (byte) 0xFF;
        return new Image(width, height, rgba);
    }

    @Override
    public void close() {
        deliverFinished(true);
        for (PixelBuffer buffer : free) GL15.glDeleteBuffers(buffer.id);
        free.clear();
    }
}
