package lt.tsx.headlessmc.http;

import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.FrameStatistics;
import lt.tsx.headlessmc.render.Image;
import lt.tsx.headlessmc.render.LevelCamera;
import lt.tsx.headlessmc.render.LevelView;
import lt.tsx.headlessmc.render.RenderedFrame;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LevelPicture {
    private static final Logger LOGGER = LoggerFactory.getLogger(LevelPicture.class);

    private LevelPicture() {
    }

    public static CompletableFuture<Image> take(Level level, CameraPose pose, PictureRequest request) {
        long start = System.nanoTime();
        LevelView view = LevelView.open(level);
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
