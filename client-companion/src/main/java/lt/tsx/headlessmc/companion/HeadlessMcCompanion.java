package lt.tsx.headlessmc.companion;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import lt.tsx.headlessmc.http.ClientPictureSources;
import lt.tsx.headlessmc.http.HttpEndpoint;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

@Mod(value = HeadlessMcCompanion.MOD_ID, dist = Dist.CLIENT)
public final class HeadlessMcCompanion {
    public static final String MOD_ID = "headlessmc_companion";
    private static final Logger LOGGER = LogUtils.getLogger();

    public HeadlessMcCompanion(ModContainer container, IEventBus modEvents) {
        ClientPictureSources sources = ClientPictureSources.followJoinedServer();
        container.registerConfig(ModConfig.Type.CLIENT, CompanionConfig.SPEC);
        modEvents.addListener(FMLClientSetupEvent.class, event -> startHttp(sources));
    }

    private static void startHttp(ClientPictureSources sources) {
        if (!CompanionConfig.ENABLED.get()) return;
        int port = Integer.getInteger(HttpEndpoint.PORT_PROPERTY, CompanionConfig.PORT.get());
        try {
            sources.serveHttp(port, FMLPaths.GAMEDIR.get().toAbsolutePath());
        } catch (IOException e) {
            LOGGER.error("HeadlessMC companion could not start its HTTP endpoint on port {}", port, e);
        }
    }
}
