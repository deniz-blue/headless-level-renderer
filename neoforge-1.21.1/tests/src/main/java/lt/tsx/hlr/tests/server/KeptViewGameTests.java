package lt.tsx.hlr.tests.server;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class KeptViewGameTests {
    private static final int WIDTH = 96;
    private static final int HEIGHT = 54;

    private KeptViewGameTests() {
    }

    @GameTest(templateNamespace = HeadlessLevelRenderer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void keptViewDrawsBlockChangeLikeFreshView(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = GameTestSupport.onFloor(helper, 4.5, 1.5).add(0, 3, 0);
        CameraPose pose = new CameraPose(eye.x, eye.y, eye.z, 0.0F, 45.0F);
        BlockPos column = helper.absolutePos(new BlockPos(4, GameTestSupport.FLOOR_LAYER + 1, 4));
        AtomicReference<CompletableFuture<Image>> before = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> kept = new AtomicReference<>();
        AtomicReference<CompletableFuture<Image>> fresh = new AtomicReference<>();
        helper.startSequence()
            .thenExecute(() -> before.set(GameTestSupport.pictureThroughKeptView(level, pose, WIDTH, HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, before.get(), "first picture through the kept view"))
            .thenExecute(() -> {
                level.setBlockAndUpdate(column, Blocks.RED_CONCRETE.defaultBlockState());
                level.setBlockAndUpdate(column.above(), Blocks.GLOWSTONE.defaultBlockState());
            })
            .thenIdle(5)
            .thenExecute(() -> kept.set(GameTestSupport.pictureThroughKeptView(level, pose, WIDTH, HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, kept.get(), "second picture through the kept view"))
            .thenExecute(() -> fresh.set(GameTestSupport.pictureOf(level, pose, WIDTH, HEIGHT)))
            .thenWaitUntil(() -> GameTestSupport.assertFinished(helper, fresh.get(), "picture through a fresh view"))
            .thenExecute(() -> {
                helper.assertFalse(Arrays.equals(before.get().join().rgba(), kept.get().join().rgba()), "the kept view does not draw the changed blocks");
                helper.assertTrue(Arrays.equals(kept.get().join().rgba(), fresh.get().join().rgba()), "the kept view and a fresh view draw different pictures");
            })
            .thenSucceed();
    }
}
