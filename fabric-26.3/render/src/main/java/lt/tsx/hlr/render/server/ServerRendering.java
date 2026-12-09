package lt.tsx.hlr.render.server;

import lt.tsx.hlr.render.LevelViews;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class ServerRendering implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> LevelViews.closeServerViews());
    }
}
