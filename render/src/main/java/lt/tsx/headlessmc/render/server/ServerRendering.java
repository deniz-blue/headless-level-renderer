package lt.tsx.headlessmc.render.server;

import java.lang.reflect.Method;
import lt.tsx.headlessmc.render.LevelViews;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(value = "headlessmc", dist = {Dist.DEDICATED_SERVER, Dist.CLIENT})
public final class ServerRendering {
    public ServerRendering(IEventBus modBus) {
        if (!DistReportedToMods.onDedicatedServer()) return;
        if (DistReportedToMods.reportingClientOnServer()) {
            DistReportedToMods.reportClientLoading(true);
            modBus.addListener(FMLLoadCompleteEvent.class, event -> DistReportedToMods.reportRealDist());
            CreateClientOnServer.tickAnimationsWithServer();
        } else {
            modBus.addListener(RegisterClientExtensionsEvent.class, ServerRendering::registerNeoForgeFluidTextures);
        }
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> LevelViews.tickServerViews());
    }

    private static void registerNeoForgeFluidTextures(RegisterClientExtensionsEvent event) {
        try {
            Method register = Class.forName("net.neoforged.neoforge.client.ClientNeoForgeMod")
                .getDeclaredMethod("onRegisterClientExtensions", RegisterClientExtensionsEvent.class);
            register.setAccessible(true);
            register.invoke(null, event);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not register NeoForge's water and lava textures", e);
        }
    }
}
