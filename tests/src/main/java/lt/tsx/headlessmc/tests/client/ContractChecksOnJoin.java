package lt.tsx.headlessmc.tests.client;

import com.mojang.logging.LogUtils;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.client.ClientSessions;
import lt.tsx.headlessmc.client.windowless.HeadlessMcClient;
import lt.tsx.headlessmc.tests.ContractCheck;
import lt.tsx.headlessmc.tests.ContractChecks;
import net.minecraft.client.Minecraft;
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
        if (started || !Boolean.getBoolean(ASKED_PROPERTY) || minecraft.player == null || minecraft.screen != null || ClientSessions.joined().isEmpty()) return;
        started = true;
        Session session = ClientSessions.joined().get();
        Thread.ofPlatform().name("Client contract checks").daemon().start(() -> runAll(session));
    }

    private static void runAll(Session session) {
        int passed = 0;
        for (ContractCheck check : ContractChecks.all()) {
            try {
                check.body().run(session);
                passed++;
                LOGGER.info("Contract check {} passed", check.name());
            } catch (RuntimeException | AssertionError e) {
                LOGGER.error("Contract check {} failed: {}", check.name(), e.toString(), e);
            }
        }
        LOGGER.info("Contract checks finished: {} of {} passed", passed, ContractChecks.all().size());
    }
}
