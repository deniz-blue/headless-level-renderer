package lt.tsx.headlessmc.render.server;

import lt.tsx.headlessmc.render.LevelViews;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class ServerRendering implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> LevelViews.closeServerViews());
    }
}
