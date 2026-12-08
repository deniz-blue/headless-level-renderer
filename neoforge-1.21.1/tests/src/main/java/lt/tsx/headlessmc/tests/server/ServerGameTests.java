package lt.tsx.headlessmc.tests.server;

import lt.tsx.headlessmc.server.HeadlessMcServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

@EventBusSubscriber(modid = HeadlessMcServer.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ServerGameTests {
    private ServerGameTests() {
    }

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(LevelPictureGameTests.class);
        event.register(SharedViewGameTests.class);
        event.register(UnloadedChunkGameTests.class);
        if (ModList.get().isLoaded("create")) event.register(CreateGameTests.class);
    }
}
