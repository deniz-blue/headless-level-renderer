package lt.tsx.headlessmc.http;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.Image;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ClientPictureSources implements PictureSources {
    private static final Logger LOGGER = LoggerFactory.getLogger(ClientPictureSources.class);

    private volatile JoinedServer joined;

    private record JoinedServer(String playerName, Connection connection, Set<CompletableFuture<Image>> pendingPictures) {
        private IllegalStateException closed() {
            return new IllegalStateException("session " + playerName + " is closed");
        }
    }

    private ClientPictureSources() {
    }

    public static ClientPictureSources followJoinedServer() {
        ClientPictureSources sources = new ClientPictureSources();
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class,
            event -> sources.loggedIn(event.getPlayer().getGameProfile().getName(), event.getConnection()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> sources.loggedOut());
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> {
            if (event.getNewScreen() instanceof DisconnectedScreen screen) LOGGER.warn("HeadlessMC disconnected: {}", screen.getNarrationMessage().getString());
        });
        return sources;
    }

    public HttpEndpoint serveHttp(int port, Path gameDirectory) throws IOException {
        HttpEndpoint endpoint = HttpEndpoint.start(port, gameDirectory, this);
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("HTTP endpoint shutdown").unstarted(endpoint::stop));
        LOGGER.info("HTTP endpoint at http://127.0.0.1:{}/, bearer token in {}", endpoint.port(), gameDirectory.resolve(HttpEndpoint.TOKEN_FILE));
        return endpoint;
    }

    @Override
    public List<String> names() {
        JoinedServer server = joined;
        return server == null ? List.of() : List.of(server.playerName());
    }

    @Override
    public Optional<PictureSource> find(String name) {
        JoinedServer server = joined;
        if (server == null || !server.playerName().equals(name)) return Optional.empty();
        return Optional.of(request -> takePicture(server, request));
    }

    private void loggedIn(String playerName, Connection connection) {
        JoinedServer current = joined;
        if (current != null && current.connection() == connection) return;
        close(current);
        joined = new JoinedServer(playerName, connection, ConcurrentHashMap.newKeySet());
        LOGGER.info("HeadlessMC session {} joined {}", playerName, connection.getLoggableAddress(true));
    }

    private void loggedOut() {
        JoinedServer current = joined;
        joined = null;
        if (current == null) return;
        close(current);
        LOGGER.info("HeadlessMC session {} left", current.playerName());
    }

    private static void close(JoinedServer server) {
        if (server != null) server.pendingPictures().forEach(picture -> picture.completeExceptionally(server.closed()));
    }

    private CompletableFuture<Image> takePicture(JoinedServer server, PictureRequest request) {
        CompletableFuture<Image> picture = new CompletableFuture<>();
        server.pendingPictures().add(picture);
        picture.whenComplete((image, failure) -> server.pendingPictures().remove(picture));
        Minecraft.getInstance().execute(() -> {
            if (joined != server) {
                picture.completeExceptionally(server.closed());
                return;
            }
            try {
                takeFromGame(server.playerName(), request).whenComplete((image, failure) -> {
                    if (failure == null) picture.complete(image);
                    else picture.completeExceptionally(failure);
                });
            } catch (RuntimeException e) {
                picture.completeExceptionally(e);
            }
        });
        return picture;
    }

    private static CompletableFuture<Image> takeFromGame(String playerName, PictureRequest request) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) throw new IllegalStateException(playerName + " is not in a level");
        CameraPose pose = request.pose().orElseGet(() -> eyesOf(playerName, minecraft.player));
        return LevelPicture.take(minecraft.level, pose, request);
    }

    private static CameraPose eyesOf(String playerName, LocalPlayer player) {
        if (player == null) throw new IllegalArgumentException(playerName + " has no player, so a Picture needs a camera");
        Vec3 eyes = player.getEyePosition();
        return new CameraPose(eyes.x, eyes.y, eyes.z, player.getYRot(), player.getXRot());
    }
}
