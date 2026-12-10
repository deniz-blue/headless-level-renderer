package lt.tsx.hlr.companion.http;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import lt.tsx.hlr.api.ViewableLevel;
import lt.tsx.hlr.api.ViewableLevels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompanionEndpoint {
    public static final String SOCKET_FILE = "hlr-companion.sock";
    public static final String TOKEN_FILE = "hlr-companion-token";
    public static final String PORT_FILE = "hlr-companion-port";
    private static final Logger LOGGER = LoggerFactory.getLogger(CompanionEndpoint.class);

    private final CompanionRoutes routes;
    private final boolean warmUpEnabled;
    private final List<HttpListener> listeners = new ArrayList<>();
    private final List<Path> files = new ArrayList<>();
    private Optional<Path> socketFile = Optional.empty();
    private OptionalInt port = OptionalInt.empty();

    private CompanionEndpoint(ViewableLevels levels, boolean warmUpEnabled) {
        this.routes = new CompanionRoutes(levels);
        this.warmUpEnabled = warmUpEnabled;
    }

    public static Optional<CompanionEndpoint> startFromConfig(Path gameFolder, ViewableLevels levels) {
        try {
            CompanionSettings settings = CompanionSettings.readOrCreate(gameFolder.resolve("config").resolve(CompanionSettings.FILE_NAME));
            return Optional.of(start(gameFolder, settings, levels));
        } catch (IOException | RuntimeException e) {
            LOGGER.error("The companion could not start its endpoint", e);
            return Optional.empty();
        }
    }

    public static CompanionEndpoint start(Path gameFolder, CompanionSettings settings, ViewableLevels levels) throws IOException {
        CompanionEndpoint endpoint = new CompanionEndpoint(levels, settings.warmUpEnabled());
        try {
            if (settings.socketEnabled()) endpoint.listenOnSocketFile(gameFolder.resolve(SOCKET_FILE));
            if (settings.portEnabled()) endpoint.listenOnPort(gameFolder, settings.portNumber());
        } catch (IOException | RuntimeException e) {
            endpoint.stop();
            throw e;
        }
        if (endpoint.listeners.isEmpty()) LOGGER.warn("Both the socket and the port are off in {}: nothing is listening", CompanionSettings.FILE_NAME);
        endpoint.listeners.forEach(HttpListener::start);
        return endpoint;
    }

    public Optional<Path> socketFile() {
        return socketFile;
    }

    public OptionalInt port() {
        return port;
    }

    public void takeWarmUpPicture(ViewableLevel level, int spawnX, int spawnY, int spawnZ) {
        if (!warmUpEnabled) return;
        long start = System.nanoTime();
        LevelPicture.take(level, PictureRequest.overlooking(spawnX, spawnY, spawnZ)).whenComplete((picture, failure) -> {
            if (failure != null) LOGGER.warn("The warm-up picture failed", failure);
            else LOGGER.info("The renderer warmed up in {} ms", (System.nanoTime() - start) / 1_000_000);
        });
    }

    public void stopWhenProcessExits() {
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("Companion shutdown").unstarted(this::stop));
    }

    public synchronized void stop() {
        listeners.forEach(HttpListener::close);
        listeners.clear();
        routes.close();
        for (Path file : files) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                LOGGER.warn("Could not remove {}: {}", file, e.toString());
            }
        }
        files.clear();
    }

    private void listenOnSocketFile(Path file) throws IOException {
        removeStaleSocketFile(file);
        ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            server.bind(UnixDomainSocketAddress.of(file));
        } catch (IOException e) {
            server.close();
            throw new IOException("could not bind " + file + " (" + file.toString().getBytes().length + " bytes; a socket path is limited to about 100): " + e.getMessage(), e);
        }
        files.add(file);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException e) {
            LOGGER.debug("No POSIX permissions on {}", file);
        }
        listeners.add(new HttpListener(server, Access.OPEN, routes, "socket"));
        socketFile = Optional.of(file);
        LOGGER.info("Companion socket at {}", file);
    }

    private void listenOnPort(Path gameFolder, int requested) throws IOException {
        BearerToken token = BearerToken.readOrCreate(gameFolder.resolve(TOKEN_FILE));
        ServerSocketChannel server = ServerSocketChannel.open();
        try {
            server.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), requested));
        } catch (IOException e) {
            server.close();
            throw e;
        }
        int bound = ((InetSocketAddress) server.getLocalAddress()).getPort();
        Path portFile = gameFolder.resolve(PORT_FILE);
        Files.writeString(portFile, bound + "\n");
        files.add(portFile);
        listeners.add(new HttpListener(server, Access.localhostWithToken(token), routes, "port"));
        port = OptionalInt.of(bound);
        LOGGER.info("Companion port at http://127.0.0.1:{}/, bearer token in {}", bound, gameFolder.resolve(TOKEN_FILE));
    }

    private static void removeStaleSocketFile(Path file) throws IOException {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return;
        if (isListening(file)) throw new IOException(file + " is in use by another process");
        Files.delete(file);
    }

    private static boolean isListening(Path socketFile) {
        try (SocketChannel probe = SocketChannel.open(UnixDomainSocketAddress.of(socketFile))) {
            return probe.isConnected();
        } catch (IOException e) {
            return false;
        }
    }
}
