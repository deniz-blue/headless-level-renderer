package lt.tsx.headlessmc.http;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.FrameStatistics;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.LevelCamera;
import lt.tsx.headlessmc.api.LevelView;
import lt.tsx.headlessmc.api.RenderedFrame;
import lt.tsx.headlessmc.api.ViewableLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class LevelPicture {
    private static final Logger LOGGER = LoggerFactory.getLogger(LevelPicture.class);

    private LevelPicture() {
    }

    static CompletableFuture<Image> take(ViewableLevel level, PictureRequest request) {
        return CompletableFuture.supplyAsync(() -> takeOnLevelThread(level, request), level.levelThread()).thenCompose(Function.identity());
    }

    private static CompletableFuture<Image> takeOnLevelThread(ViewableLevel level, PictureRequest request) {
        CameraPose pose = request.pose().or(level::playerEyes).orElseThrow(
            () -> new IllegalArgumentException(level.id() + " has no player, so a Picture needs a camera")
        );
        long start = System.nanoTime();
        LevelView view = level.openView();
        LevelCamera camera = view.createCamera(pose, request.width(), request.height(), request.options());
        return camera.render().whenComplete((frame, failure) -> {
            FrameStatistics statistics = camera.takeStatistics();
            view.close();
            if (failure != null) return;
            LOGGER.info(
                "Picture took {} ms on the game thread, {} ms in all",
                Math.round(statistics.tickMillisAverage() * statistics.gameTicks()), (System.nanoTime() - start) / 1_000_000
            );
        }).thenApply(RenderedFrame::pixels);
    }
}
