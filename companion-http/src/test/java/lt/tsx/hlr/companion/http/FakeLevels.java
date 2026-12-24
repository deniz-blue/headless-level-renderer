package lt.tsx.hlr.companion.http;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.FrameStatistics;
import lt.tsx.hlr.api.FrameStatisticsCounter;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelCamera;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.LevelViewOptions;
import lt.tsx.hlr.api.RenderedFrame;
import lt.tsx.hlr.api.ViewableLevel;
import lt.tsx.hlr.api.ViewableLevels;

final class FakeLevels {
    static final CameraPose EYES = new CameraPose(9, 8, 7, 6, 5);

    final List<String> names = new ArrayList<>(List.of("alpha"));
    final List<Taken> taken = new ArrayList<>();
    int closedViews;
    final CountDownLatch slowPictureStarted = new CountDownLatch(1);
    final CompletableFuture<RenderedFrame> slowFrame = new CompletableFuture<>();

    final ViewableLevels levels = new ViewableLevels() {
        @Override
        public List<String> ids() {
            return names;
        }

        @Override
        public Optional<ViewableLevel> find(String id) {
            return names.contains(id) ? Optional.of(new FakeLevel(id)) : Optional.empty();
        }
    };

    record Taken(Optional<CameraPose> pose, int width, int height, LevelViewOptions options) {
    }

    final class FakeLevel implements ViewableLevel {
        private final String id;

        private FakeLevel(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Executor levelThread() {
            return Runnable::run;
        }

        @Override
        public Optional<CameraPose> playerEyes() {
            return id.equals("empty") ? Optional.empty() : Optional.of(EYES);
        }

        @Override
        public LevelView openView() {
            return new FakeView(id);
        }
    }

    final class FakeView implements LevelView {
        private final String id;
        private boolean closed;

        private FakeView(String id) {
            this.id = id;
        }

        @Override
        public LevelCamera createCamera(CameraPose pose, int width, int height, LevelViewOptions options) {
            taken.add(new Taken(Optional.of(pose), width, height, options));
            if (!id.equals("slow")) return new FakeCamera(id, width, height, Optional.empty());
            slowPictureStarted.countDown();
            return new FakeCamera(id, width, height, Optional.of(slowFrame));
        }

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public void close() {
            closed = true;
            closedViews++;
        }
    }

    record FakeCamera(String id, int width, int height, Optional<CompletableFuture<RenderedFrame>> slow) implements LevelCamera {
        @Override
        public CompletableFuture<RenderedFrame> render() {
            if (slow.isPresent()) return slow.get();
            if (id.equals("broken")) return CompletableFuture.failedFuture(new IllegalStateException("internal detail"));
            return CompletableFuture.completedFuture(new RenderedFrame(new Image(width, height, new byte[width * height * 4])));
        }

        @Override
        public FrameStatistics takeStatistics() {
            return new FrameStatisticsCounter().takeStatistics();
        }

        @Override
        public void moveTo(CameraPose pose) {
        }

        @Override
        public void startStreaming(int framesPerSecond, Consumer<RenderedFrame> frames) {
        }

        @Override
        public void stopStreaming() {
        }

        @Override
        public CameraPose pose() {
            return EYES;
        }

        @Override
        public LevelViewOptions options() {
            return LevelViewOptions.DEFAULT;
        }

        @Override
        public boolean isClosed() {
            return false;
        }

        @Override
        public void close() {
        }
    }
}
