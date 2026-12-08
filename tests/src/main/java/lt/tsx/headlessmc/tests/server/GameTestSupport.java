package lt.tsx.headlessmc.tests.server;

import java.util.concurrent.CompletableFuture;
import net.minecraft.gametest.framework.GameTestHelper;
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

    static void assertFinished(GameTestHelper helper, CompletableFuture<?> work, String what) {
        if (work.isCompletedExceptionally()) {
            Throwable failure = work.exceptionNow();
            helper.fail(what + " failed: " + (failure.getMessage() != null ? failure.getMessage() : failure.toString()));
        }
        helper.assertTrue(work.isDone(), what + " has not finished");
    }
}
