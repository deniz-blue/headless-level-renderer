package lt.tsx.headlessmc.server.gametest;

import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.server.ServerSessions;
import lt.tsx.headlessmc.server.bot.BotSession;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.world.phys.Vec3;

final class GameTestBots {
    static final int FLOOR_LAYER = 1;
    static final double STANDING_HEIGHT = FLOOR_LAYER + 1.0;

    private GameTestBots() {
    }

    static Vec3 onFloor(GameTestHelper helper, double x, double z) {
        return helper.absoluteVec(new Vec3(x, STANDING_HEIGHT, z));
    }

    static CompletableFuture<BotSession> spawnOnFloor(GameTestHelper helper, String name, double x, double z) {
        helper.testInfo.addListener(new BotRemovalOnTestEnd(name));
        return ServerSessions.spawnBot(helper.getLevel().getServer(), name, onFloor(helper, x, z));
    }

    static void assertSpawned(GameTestHelper helper, CompletableFuture<BotSession> bot) {
        String state = bot.isCompletedExceptionally() ? bot.exceptionNow().getMessage() : "still logging in";
        helper.assertTrue(bot.isDone() && !bot.isCompletedExceptionally(), "bot has not spawned: " + state);
    }

    static void assertFinished(GameTestHelper helper, CompletableFuture<?> work, String what) {
        if (work.isCompletedExceptionally()) {
            Throwable failure = work.exceptionNow();
            helper.fail(what + " failed: " + (failure.getMessage() != null ? failure.getMessage() : failure.toString()));
        }
        helper.assertTrue(work.isDone(), what + " has not finished");
    }

    private record BotRemovalOnTestEnd(String botName) implements GameTestListener {
        @Override
        public void testStructureLoaded(GameTestInfo test) {
        }

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            Bots.find(botName).ifPresent(Bots::remove);
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            Bots.find(botName).ifPresent(Bots::remove);
        }

        @Override
        public void testAddedForRerun(GameTestInfo original, GameTestInfo rerun, GameTestRunner runner) {
        }
    }
}
