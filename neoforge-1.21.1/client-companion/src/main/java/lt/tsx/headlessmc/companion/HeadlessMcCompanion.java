package lt.tsx.headlessmc.companion;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import lt.tsx.headlessmc.client.levels.JoinedServerLevels;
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
        JoinedServerLevels levels = JoinedServerLevels.followJoinedServer();
        container.registerConfig(ModConfig.Type.CLIENT, CompanionConfig.SPEC);
        modEvents.addListener(FMLClientSetupEvent.class, event -> startHttp(levels));
    }

    private static void startHttp(JoinedServerLevels levels) {
        if (!CompanionConfig.ENABLED.get()) return;
        int port = Integer.getInteger(HttpEndpoint.PORT_PROPERTY, CompanionConfig.PORT.get());
        try {
            HttpEndpoint.start(port, FMLPaths.GAMEDIR.get().toAbsolutePath(), levels).stopWhenProcessExits();
        } catch (IOException e) {
            LOGGER.error("HeadlessMC companion could not start its HTTP endpoint on port {}", port, e);
        }
    }
}
