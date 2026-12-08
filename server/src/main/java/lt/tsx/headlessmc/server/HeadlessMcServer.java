package lt.tsx.headlessmc.server;

import com.mojang.logging.LogUtils;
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
import org.slf4j.Logger;

@Mod(value = HeadlessMcServer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class HeadlessMcServer {
    public static final String MOD_ID = "headlessmc";
    public static final int DEFAULT_HTTP_PORT = 25613;
    private static final Logger LOGGER = LogUtils.getLogger();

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
            HttpEndpoint endpoint = HttpEndpoint.start(port, folder, new ServerPictureSources(server));
            LOGGER.info("HTTP endpoint at http://127.0.0.1:{}/, bearer token in {}", endpoint.port(), folder.resolve(HttpEndpoint.TOKEN_FILE));
            return endpoint;
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the HTTP endpoint on port " + port, e);
        }
    }
}
