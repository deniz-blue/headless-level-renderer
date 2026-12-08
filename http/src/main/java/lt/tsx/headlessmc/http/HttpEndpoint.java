package lt.tsx.headlessmc.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lt.tsx.headlessmc.api.ViewableLevel;
import lt.tsx.headlessmc.api.ViewableLevels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HttpEndpoint {
    public static final String PORT_PROPERTY = "headlessmc.http.port";
    public static final String TOKEN_FILE = "http-token";
    public static final String PORT_FILE = "http-port";
    public static final int DEFAULT_DEDICATED_SERVER_PORT = 25613;
    private static final Logger LOGGER = LoggerFactory.getLogger(HttpEndpoint.class);
    private static final int HTTP_THREADS = 4;
    private static final String INDEX_PATH = "/";
    private static final String PICTURE_PATH = "/picture";
    private static final String SESSION_PARAMETER = "session";

    private final HttpServer http;
    private final ExecutorService threads = Executors.newFixedThreadPool(HTTP_THREADS, Thread.ofPlatform().name("HTTP endpoint ", 1).daemon().factory());
    private final BearerToken token;
    private final ViewableLevels levels;
    private final ExecutorService encoders = Executors.newVirtualThreadPerTaskExecutor();
    private final Path portFile;

    private HttpEndpoint(HttpServer http, BearerToken token, ViewableLevels levels, Path portFile) {
        this.http = http;
        this.token = token;
        this.levels = levels;
        this.portFile = portFile;
    }

    public static HttpEndpoint startOnDedicatedServer(Path folder, ViewableLevels levels) {
        int port = Integer.getInteger(PORT_PROPERTY, DEFAULT_DEDICATED_SERVER_PORT);
        try {
            return start(port, folder, levels);
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the HTTP endpoint on port " + port, e);
        }
    }

    public static HttpEndpoint start(int port, Path folder, ViewableLevels levels) throws IOException {
        BearerToken token = BearerToken.readOrCreate(folder.resolve(TOKEN_FILE));
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 0);
        HttpEndpoint endpoint = new HttpEndpoint(http, token, levels, folder.resolve(PORT_FILE));
        http.setExecutor(endpoint.threads);
        http.createContext("/", endpoint::handle);
        http.start();
        Files.writeString(endpoint.portFile, endpoint.port() + "\n");
        LOGGER.info("HTTP endpoint at http://127.0.0.1:{}/, bearer token in {}", endpoint.port(), folder.resolve(TOKEN_FILE));
        return endpoint;
    }

    public void stopWhenProcessExits() {
        Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().name("HTTP endpoint shutdown").unstarted(this::stop));
    }

    public int port() {
        return http.getAddress().getPort();
    }

    public void stop() {
        http.stop(0);
        threads.shutdownNow();
        encoders.shutdownNow();
        try {
            Files.deleteIfExists(portFile);
        } catch (IOException e) {
            LOGGER.warn("Could not remove {}: {}", portFile, e.toString());
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            Optional<Response> refusal = refusal(exchange);
            if (refusal.isPresent()) {
                send(exchange, refusal.get());
                return;
            }
            String path = exchange.getRequestURI().getPath();
            if (!path.equals(INDEX_PATH) && !path.equals(PICTURE_PATH)) {
                send(exchange, Response.error(404, "no route " + path + "; routes are " + INDEX_PATH + " and " + PICTURE_PATH));
                return;
            }
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().add("Allow", "GET");
                send(exchange, Response.error(405, path + " answers GET"));
                return;
            }
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            answer(path, query).whenCompleteAsync((response, failure) -> reply(exchange, path, response, failure), threads);
        } catch (RequestFailure e) {
            send(exchange, Response.error(e.status(), e.getMessage()));
        } catch (RuntimeException e) {
            LOGGER.error("HTTP request failed", e);
            send(exchange, Response.error(500, "internal error, see the game log"));
        }
    }

    private CompletableFuture<Response> answer(String path, Map<String, String> query) {
        try {
            return path.equals(INDEX_PATH) ? CompletableFuture.completedFuture(index()) : picture(query);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private Response index() {
        JsonArray sessions = new JsonArray();
        for (String name : levels.ids()) {
            JsonObject session = new JsonObject();
            session.addProperty("name", name);
            sessions.add(session);
        }
        JsonObject index = new JsonObject();
        index.add("sessions", sessions);
        return Response.json(index);
    }

    private CompletableFuture<Response> picture(Map<String, String> parameters) {
        Map<String, String> query = new HashMap<>(parameters);
        ViewableLevel level = level(Optional.ofNullable(query.remove(SESSION_PARAMETER)));
        PictureRequest request = PictureRequest.fromQuery(query);
        return LevelPicture.take(level, request).thenApplyAsync(
            image -> Response.png(PngEncoding.encode(image), image.width() + "x" + image.height()), encoders
        );
    }

    private ViewableLevel level(Optional<String> name) {
        if (name.isPresent()) {
            return levels.find(name.get()).orElseThrow(() -> new RequestFailure(404, "no session named " + name.get() + "; sessions: " + levels.ids()));
        }
        List<String> names = levels.ids();
        if (names.size() > 1) throw new RequestFailure(SESSION_PARAMETER + " is required; sessions: " + names);
        if (names.isEmpty()) throw new RequestFailure(404, "there is no session yet");
        return levels.find(names.getFirst()).orElseThrow(() -> new RequestFailure(404, "the session closed"));
    }

    private Optional<Response> refusal(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isLoopbackOrigin(origin)) return Optional.of(Response.error(403, "origin not allowed: " + origin));
        if (!token.matchesAuthorizationHeader(exchange.getRequestHeaders().getFirst("Authorization"))) return Optional.of(Response.error(401, "missing or wrong bearer token"));
        return Optional.empty();
    }

    private static boolean isLoopbackOrigin(String origin) {
        try {
            String host = URI.create(origin).getHost();
            return "localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> query = new HashMap<>();
        if (raw == null || raw.isEmpty()) return query;
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            String name = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
            String value = equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            if (query.put(name, value) != null) throw new RequestFailure("parameter " + name + " is given twice");
        }
        return query;
    }

    private void reply(HttpExchange exchange, String path, Response response, Throwable failure) {
        try {
            send(exchange, failure == null ? response : failed(path, failure));
        } catch (RuntimeException e) {
            LOGGER.warn("HTTP answer could not be sent: {}", e.toString());
        }
    }

    private static Response failed(String path, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof RequestFailure request) return Response.error(request.status(), request.getMessage());
        if (cause instanceof IllegalArgumentException) return Response.error(400, cause.getMessage());
        LOGGER.error("HTTP route {} failed", path, cause);
        return Response.error(500, path + " failed: " + cause + " (stack trace in the game log)");
    }

    private static void send(HttpExchange exchange, Response response) {
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", response.contentType());
            response.headers().forEach((name, value) -> exchange.getResponseHeaders().set(name, value));
            exchange.sendResponseHeaders(response.status(), response.body().length == 0 ? -1 : response.body().length);
            if (response.body().length > 0) exchange.getResponseBody().write(response.body());
        } catch (IOException e) {
            LOGGER.warn("HTTP answer could not be sent: {}", e.toString());
        }
    }
}
