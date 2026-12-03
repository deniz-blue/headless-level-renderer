package lt.tsx.headlessmc.client;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.http.HttpEndpoint;
import lt.tsx.headlessmc.http.SessionRoutes;
import lt.tsx.headlessmc.render.LevelViews;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

public final class ClientAdapter {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final HandlerRegistry handlers;

    private ClientAdapter(HandlerRegistry handlers) {
        this.handlers = handlers;
    }

    public static ClientAdapter start() {
        return start(() -> { });
    }

    public static ClientAdapter start(Runnable beforeViewsTick) {
        List<Extension> extensions = Extensions.discover(ClientAdapter.class);
        LOGGER.info("HeadlessMC client found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        ClientAdapter adapter = new ClientAdapter(Extensions.register(extensions));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class,
            event -> ClientSessions.loggedIn(event.getPlayer().getGameProfile().getName(), event.getConnection(), adapter.handlers));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> ClientSessions.loggedOut());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            beforeViewsTick.run();
            LevelViews.tickClientViews();
        });
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> {
            if (event.getNewScreen() instanceof DisconnectedScreen screen) LOGGER.warn("HeadlessMC disconnected: {}", screen.getNarrationMessage().getString());
        });
        return adapter;
    }

    public HttpEndpoint startHttp(int port, Path gameDirectory) throws IOException {
        HttpEndpoint endpoint = HttpEndpoint.start(port, gameDirectory, new SessionRoutes(new ClientSessions(), handlers.all()).routes(List.of()));
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("HTTP endpoint shutdown").unstarted(endpoint::stop));
        LOGGER.info("HTTP endpoint at http://127.0.0.1:{}/, bearer token in {}", endpoint.port(), gameDirectory.resolve(HttpEndpoint.TOKEN_FILE));
        return endpoint;
    }
}
