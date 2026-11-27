package lt.tsx.headlessmc.server.gametest;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.conformance.Conformance;
import lt.tsx.headlessmc.conformance.ConformanceCheck;
import lt.tsx.headlessmc.conformance.Stage;
import lt.tsx.headlessmc.server.bot.BotSession;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder("headlessmc")
public final class ConformanceGameTests {
    private static final int TIMEOUT_TICKS = 1200;
    private static final BlockPos RELATIVE_FLOOR = new BlockPos(1, GameTestBots.FLOOR_LAYER, 3);

    private ConformanceGameTests() {
    }

    @GameTestGenerator
    public static Collection<TestFunction> conformance() {
        return Conformance.checks().stream()
            .map(check -> new TestFunction("conformance", "conformance." + check.name(), "headlessmc:bot_arena", TIMEOUT_TICKS, 0, true, helper -> run(helper, check)))
            .toList();
    }

    private static void run(GameTestHelper helper, ConformanceCheck check) {
        CompletableFuture<BotSession> spawned = GameTestBots.spawnOnFloor(helper, botName(check), 1.5, 1.5);
        AtomicReference<CompletableFuture<Void>> result = new AtomicReference<>();
        helper.startSequence()
            .thenWaitUntil(() -> GameTestBots.assertSpawned(helper, spawned))
            .thenExecute(() -> {
                ServerPlayer player = spawned.join().player();
                player.getInventory().setItem(player.getInventory().selected, new ItemStack(Items.STONE, 64));
                BlockPos floor = helper.absolutePos(RELATIVE_FLOOR);
                Stage stage = new Stage(floor.getX(), floor.getY(), floor.getZ());
                result.set(CompletableFuture.runAsync(() -> runCheck(check, spawned.join(), stage), runnable -> Thread.ofPlatform().name("Conformance " + check.name()).daemon().start(runnable)));
            })
            .thenWaitUntil(() -> GameTestBots.assertFinished(helper, result.get(), check.name()))
            .thenSucceed();
    }

    private static void runCheck(ConformanceCheck check, BotSession session, Stage stage) {
        try {
            check.body().run(session, stage);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String botName(ConformanceCheck check) {
        String name = "c_" + check.name();
        return name.length() > 16 ? name.substring(0, 16) : name;
    }
}
