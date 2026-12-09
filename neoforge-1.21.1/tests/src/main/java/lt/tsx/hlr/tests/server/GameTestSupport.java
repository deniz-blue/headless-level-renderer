package lt.tsx.hlr.tests.server;

import java.util.concurrent.CompletableFuture;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.RenderedFrame;
import lt.tsx.hlr.render.LevelViews;
import lt.tsx.hlr.render.PictureViews;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class GameTestSupport {
    static final String FLOOR_STRUCTURE = "stone_floor";
    static final int FLOOR_LAYER = 1;
    static final double STANDING_HEIGHT = FLOOR_LAYER + 1.0;

    private GameTestSupport() {
    }

    static Vec3 onFloor(GameTestHelper helper, double x, double z) {
        return helper.absoluteVec(new Vec3(x, STANDING_HEIGHT, z));
    }

    static CompletableFuture<Image> pictureOf(ServerLevel level, CameraPose pose, int width, int height) {
        LevelView view = LevelViews.open(level);
        return view.createCamera(pose, width, height).render()
            .whenComplete((frame, failure) -> view.close())
            .thenApply(RenderedFrame::pixels);
    }

    static CompletableFuture<Image> pictureThroughKeptView(ServerLevel level, CameraPose pose, int width, int height) {
        LevelView view = PictureViews.borrow(level, pose);
        return view.createCamera(pose, width, height).render()
            .whenComplete((frame, failure) -> view.close())
            .thenApply(RenderedFrame::pixels);
    }

    static void assertFinished(GameTestHelper helper, CompletableFuture<?> work, String what) {
        if (work.isCompletedExceptionally()) {
            Throwable failure = work.exceptionNow();
            helper.fail(what + " failed: " + (failure.getMessage() != null ? failure.getMessage() : failure.toString()));
        }
        helper.assertTrue(work.isDone(), what + " has not finished");
    }
}
