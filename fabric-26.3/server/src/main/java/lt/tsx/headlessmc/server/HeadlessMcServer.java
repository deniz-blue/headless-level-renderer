package lt.tsx.headlessmc.server;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.http.HttpEndpoint;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

public final class HeadlessMcServer implements DedicatedServerModInitializer {
    public static final int DEFAULT_HTTP_PORT = 25613;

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
        int port = Integer.getInteger(HttpEndpoint.PORT_PROPERTY, DEFAULT_HTTP_PORT);
        Path folder = server.getServerDirectory().toAbsolutePath();
        try {
            return HttpEndpoint.start(port, folder, new ServerViewableLevels(server));
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the HTTP endpoint on port " + port, e);
        }
    }
}
