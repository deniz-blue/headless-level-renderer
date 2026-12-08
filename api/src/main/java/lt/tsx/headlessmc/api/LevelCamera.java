package lt.tsx.headlessmc.api;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public interface LevelCamera extends AutoCloseable {
    int MAX_SIZE = 4096;

    CompletableFuture<RenderedFrame> render();

    void moveTo(CameraPose pose);

    void startStreaming(int framesPerSecond, Consumer<RenderedFrame> frames);

    void stopStreaming();

    FrameStatistics takeStatistics();

    CameraPose pose();

    int width();

    int height();

    LevelViewOptions options();

    boolean isClosed();

    @Override
    void close();
}
