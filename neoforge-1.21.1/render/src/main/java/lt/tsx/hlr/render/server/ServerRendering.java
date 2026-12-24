package lt.tsx.hlr.render.server;

import com.mojang.logging.LogUtils;
import lt.tsx.hlr.render.HeadlessLevelRenderer;
import lt.tsx.hlr.render.create.CreateClientOnServer;
import lt.tsx.hlr.render.LevelViews;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(value = HeadlessLevelRenderer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class ServerRendering {
    private static final Logger LOGGER = LogUtils.getLogger();

    public ServerRendering(IEventBus modBus) {
        if (!ClientClassesOnServer.areInstalled()) {
            LOGGER.error("The Minecraft client classes are not installed, so this server draws no pictures; the reason is logged earlier in this start");
            return;
        }
        modBus.register(neoForgeClientListeners());
        if (ModList.get().isLoaded("create")) CreateClientOnServer.listen(modBus);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> LevelViews.tickServerViews());
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> LevelViews.closeServerViews());
    }

    private static Class<?> neoForgeClientListeners() {
        try {
            return Class.forName("net.neoforged.neoforge.client.ClientNeoForgeMod");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("could not find NeoForge's client mod class", e);
        }
    }
}
