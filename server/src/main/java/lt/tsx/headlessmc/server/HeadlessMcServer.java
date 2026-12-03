package lt.tsx.headlessmc.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.http.HttpEndpoint;
import lt.tsx.headlessmc.http.Route;
import lt.tsx.headlessmc.http.SessionRoutes;
import lt.tsx.headlessmc.server.bot.Bots;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(value = HeadlessMcServer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class HeadlessMcServer {
    public static final String MOD_ID = "headlessmc";
    public static final int DEFAULT_HTTP_PORT = 25613;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HandlerRegistry handlers;

    public HeadlessMcServer() {
        List<Extension> extensions = Extensions.discover(HeadlessMcServer.class);
        LOGGER.info("HeadlessMC server found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        handlers = Extensions.register(extensions);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> Bots.tickConnections());
        AtomicReference<HttpEndpoint> http = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> http.set(startHttp(event.getServer())));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            HttpEndpoint endpoint = http.getAndSet(null);
            if (endpoint != null) endpoint.stop();
            Bots.removeAll();
            ServerSessions.closeLevels();
        });
    }

    public static HandlerRegistry handlers() {
        if (handlers == null) throw new IllegalStateException("the headlessmc server mod has not been constructed");
        return handlers;
    }

    private static HttpEndpoint startHttp(MinecraftServer server) {
        int port = Integer.getInteger(HttpEndpoint.PORT_PROPERTY, DEFAULT_HTTP_PORT);
        Path folder = server.getServerDirectory().toAbsolutePath();
        List<Route> routes = new SessionRoutes(new ServerSessions(server), handlers().all()).routes(ServerTools.routes(server));
        try {
            HttpEndpoint endpoint = HttpEndpoint.start(port, folder, routes);
            LOGGER.info("HTTP endpoint at http://127.0.0.1:{}/, bearer token in {}", endpoint.port(), folder.resolve(HttpEndpoint.TOKEN_FILE));
            return endpoint;
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the HTTP endpoint on port " + port, e);
        }
    }
}
