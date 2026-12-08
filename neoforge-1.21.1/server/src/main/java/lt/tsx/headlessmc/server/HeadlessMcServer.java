package lt.tsx.headlessmc.server;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.http.HttpEndpoint;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod(value = HeadlessMcServer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class HeadlessMcServer {
    public static final String MOD_ID = "headlessmc";
    public static final int DEFAULT_HTTP_PORT = 25613;

    public HeadlessMcServer() {
        AtomicReference<HttpEndpoint> http = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> http.set(startHttp(event.getServer())));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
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
