package lt.tsx.headlessmc.server;

import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.http.HttpEndpoint;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

public final class HeadlessMcServer implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        AtomicReference<HttpEndpoint> http = new AtomicReference<>();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> http.set(startHttp(server)));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            HttpEndpoint endpoint = http.getAndSet(null);
            if (endpoint != null) endpoint.stop();
        });
    }

    private static HttpEndpoint startHttp(MinecraftServer server) {
        return HttpEndpoint.startOnDedicatedServer(server.getServerDirectory().toAbsolutePath(), new ServerViewableLevels(server));
    }
}
