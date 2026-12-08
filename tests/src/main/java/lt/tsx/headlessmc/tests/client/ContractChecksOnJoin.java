package lt.tsx.headlessmc.tests.client;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import lt.tsx.headlessmc.client.windowless.HeadlessMcClient;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.tests.ContractCheck;
import lt.tsx.headlessmc.tests.ContractChecks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = HeadlessMcClient.MOD_ID, value = Dist.CLIENT)
public final class ContractChecksOnJoin {
    private static final String ASKED_PROPERTY = "headlessmc.contractChecks";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean started;

    private ContractChecksOnJoin() {
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (started || !Boolean.getBoolean(ASKED_PROPERTY) || minecraft.player == null || minecraft.screen != null) return;
        started = true;
        LocalPlayer player = minecraft.player;
        Vec3 eyes = player.getEyePosition();
        runAll(minecraft.level, new CameraPose(eyes.x, eyes.y, eyes.z, player.getYRot(), player.getXRot()));
    }

    private static void runAll(Level level, CameraPose eyes) {
        List<ContractCheck> checks = ContractChecks.all();
        AtomicInteger passed = new AtomicInteger();
        CompletableFuture<?>[] running = checks.stream().map(check -> check.body().run(level, eyes).handle((ignored, failure) -> {
            if (failure != null) {
                LOGGER.error("Contract check {} failed: {}", check.name(), failure.toString(), failure);
            } else {
                passed.incrementAndGet();
                LOGGER.info("Contract check {} passed", check.name());
            }
            return null;
        })).toArray(CompletableFuture<?>[]::new);
        CompletableFuture.allOf(running).thenRun(() -> LOGGER.info("Contract checks finished: {} of {} passed", passed.get(), checks.size()));
    }
}
