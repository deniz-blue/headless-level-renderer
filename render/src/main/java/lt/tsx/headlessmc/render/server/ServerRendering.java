package lt.tsx.headlessmc.render.server;

import lt.tsx.headlessmc.render.create.CreateOnServerViews;
import lt.tsx.headlessmc.render.LevelViews;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(value = "headlessmc", dist = Dist.DEDICATED_SERVER)
public final class ServerRendering {
    public ServerRendering(IEventBus modBus) {
        modBus.register(neoForgeClientListeners());
        if (ModList.get().isLoaded("create")) modBus.addListener(ModelEvent.RegisterAdditional.class, CreateOnServerViews::requestPartialModels);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> LevelViews.tickServerViews());
    }

    private static Class<?> neoForgeClientListeners() {
        try {
            return Class.forName("net.neoforged.neoforge.client.ClientNeoForgeMod");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("could not find NeoForge's client mod class", e);
        }
    }
}
