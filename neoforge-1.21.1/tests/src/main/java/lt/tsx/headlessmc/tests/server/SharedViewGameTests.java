package lt.tsx.headlessmc.tests.server;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelCamera;
import lt.tsx.headlessmc.api.LevelView;
import lt.tsx.headlessmc.api.LevelViewOptions;
import lt.tsx.headlessmc.api.RenderedFrame;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class SharedViewGameTests {
    private SharedViewGameTests() {
    }

    @GameTest(templateNamespace = HeadlessMcServer.MOD_ID, template = GameTestSupport.FLOOR_STRUCTURE, timeoutTicks = 1200)
    public static void camerasShareOneView(GameTestHelper helper) {
        Vec3 eye = GameTestSupport.onFloor(helper, 1.5, 1.5).add(0, 1.6, 0);
        CameraPose atFloor = new CameraPose(eye.x, eye.y, eye.z, 0.0F, 45.0F);
        CameraPose atSky = new CameraPose(eye.x, eye.y, eye.z, 0.0F, -90.0F);
        LevelView view = LevelViews.open(helper.getLevel());
        LevelCamera smooth = view.createCamera(atFloor, 64, 36);
        LevelCamera flat = view.createCamera(atSky, 48, 27, new LevelViewOptions(1.0F, 70.0F, 3, false));
        CompletableFuture<RenderedFrame> smoothFrame = smooth.render();
        CompletableFuture<RenderedFrame> flatFrame = flat.render();
        AtomicReference<CompletableFuture<RenderedFrame>> movedFrame = new AtomicReference<>();
        AtomicInteger streamed = new AtomicInteger();
        helper.startSequence()
            .thenWaitUntil(() -> {
                GameTestSupport.assertFinished(helper, smoothFrame, "first camera");
                GameTestSupport.assertFinished(helper, flatFrame, "second camera");
            })
            .thenExecute(() -> {
                helper.assertTrue(smoothFrame.join().width() == 64 && flatFrame.join().width() == 48, "a frame has another camera's size");
                flat.moveTo(atFloor);
                movedFrame.set(flat.render());
                smooth.startStreaming(20, frame -> streamed.incrementAndGet());
            })
            .thenWaitUntil(() -> {
                GameTestSupport.assertFinished(helper, movedFrame.get(), "moved camera");
                helper.assertTrue(streamed.get() >= 5, "only " + streamed.get() + " streamed frames");
            })
            .thenExecute(() -> {
                helper.assertFalse(
                    Arrays.equals(flatFrame.join().pixels().rgba(), movedFrame.get().join().pixels().rgba()), "moving the camera changed nothing"
                );
                CompletableFuture<RenderedFrame> unfinished = flat.render();
                view.close();
                helper.assertTrue(unfinished.isCompletedExceptionally(), "a frame outlived its view");
                helper.assertTrue(smooth.isClosed() && flat.isClosed(), "closing the view left a camera open");
                helper.assertTrue(smooth.render().isCompletedExceptionally(), "a closed camera accepted a render");
            })
            .thenSucceed();
    }
}
