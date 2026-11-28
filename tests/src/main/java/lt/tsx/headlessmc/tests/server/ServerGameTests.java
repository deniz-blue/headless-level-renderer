package lt.tsx.headlessmc.tests.server;

import cpw.mods.modlauncher.Launcher;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import lt.tsx.headlessmc.server.HeadlessMcServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

@EventBusSubscriber(modid = HeadlessMcServer.MOD_ID, value = {Dist.DEDICATED_SERVER, Dist.CLIENT})
public final class ServerGameTests {
    private ServerGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (!onDedicatedServer()) return;
        event.register(BotGameTests.class);
        event.register(ContractGameTests.class);
    }

    private static boolean onDedicatedServer() {
        return Launcher.INSTANCE.environment().findLaunchHandler(FMLLoader.launcherHandlerName())
            .map(handler -> ((CommonLaunchHandler) handler).getDist().isDedicatedServer())
            .orElse(false);
    }
}
