package blue.deniz.headlessrenderer.server;

import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.BotPlayers;
import java.util.concurrent.CompletableFuture;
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

    static CompletableFuture<BotPlayer> spawnOnFloor(GameTestHelper helper, String name, double x, double z) {
        helper.testInfo.addListener(new BotRemovalOnTestEnd(name));
        return BotPlayers.spawn(helper.getLevel().getServer(), name, onFloor(helper, x, z));
    }

    static void assertSpawned(GameTestHelper helper, CompletableFuture<BotPlayer> bot) {
        String state = bot.isCompletedExceptionally() ? bot.exceptionNow().getMessage() : "still logging in";
        helper.assertTrue(bot.isDone() && !bot.isCompletedExceptionally(), "bot has not spawned: " + state);
    }

    private record BotRemovalOnTestEnd(String botName) implements GameTestListener {
        @Override
        public void testStructureLoaded(GameTestInfo test) {
        }

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            BotPlayers.find(botName).ifPresent(BotPlayers::remove);
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            BotPlayers.find(botName).ifPresent(BotPlayers::remove);
        }

        @Override
        public void testAddedForRerun(GameTestInfo original, GameTestInfo rerun, GameTestRunner runner) {
        }
    }
}
