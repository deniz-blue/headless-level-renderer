package lt.tsx.headlessmc.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HttpEndpoint {
    public static final String PORT_PROPERTY = "headlessmc.http.port";
    public static final String TOKEN_FILE = "http-token";
    public static final String PORT_FILE = "http-port";
    private static final Logger LOGGER = LoggerFactory.getLogger(HttpEndpoint.class);
    private static final int HTTP_THREADS = 4;

    private final HttpServer http;
    private final ExecutorService threads = Executors.newFixedThreadPool(HTTP_THREADS, Thread.ofPlatform().name("HTTP endpoint ", 1).daemon().factory());
    private final BearerToken token;
    private final Map<String, Route> routes = new HashMap<>();
    private final Path portFile;

    private HttpEndpoint(HttpServer http, BearerToken token, List<Route> routes, Path portFile) {
        this.http = http;
        this.token = token;
        this.portFile = portFile;
        for (Route route : routes) {
            if (this.routes.put(route.path(), route) != null) throw new IllegalArgumentException("two routes for " + route.path());
        }
    }

    public static HttpEndpoint start(int port, Path folder, List<Route> routes) throws IOException {
        BearerToken token = BearerToken.readOrCreate(folder.resolve(TOKEN_FILE));
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 0);
        HttpEndpoint endpoint = new HttpEndpoint(http, token, routes, folder.resolve(PORT_FILE));
        http.setExecutor(endpoint.threads);
        http.createContext("/", endpoint::handle);
        http.start();
        Files.writeString(endpoint.portFile, endpoint.port() + "\n");
        return endpoint;
    }

    public int port() {
        return http.getAddress().getPort();
    }

    public void stop() {
        http.stop(0);
        threads.shutdownNow();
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
            Route route = routes.get(path);
            if (route == null) {
                send(exchange, Response.error(404, "no route " + path + "; GET / lists them"));
                return;
            }
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().add("Allow", "GET");
                send(exchange, Response.error(405, path + " answers GET"));
                return;
            }
            Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
            callHandler(route, query).whenCompleteAsync((response, failure) -> reply(exchange, route, response, failure), threads);
        } catch (RequestFailure e) {
            send(exchange, Response.error(e.status(), e.getMessage()));
        } catch (RuntimeException e) {
            LOGGER.error("HTTP request failed", e);
            send(exchange, Response.error(500, "internal error, see the game log"));
        }
    }

    private static CompletableFuture<Response> callHandler(Route route, Map<String, String> query) {
        try {
            return route.handler().handle(query);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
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

    private void reply(HttpExchange exchange, Route route, Response response, Throwable failure) {
        try {
            send(exchange, failure == null ? response : failed(route, failure));
        } catch (RuntimeException e) {
            LOGGER.warn("HTTP answer could not be sent: {}", e.toString());
        }
    }

    private static Response failed(Route route, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof RequestFailure request) return Response.error(request.status(), request.getMessage());
        if (cause instanceof IllegalArgumentException) return Response.error(400, cause.getMessage());
        LOGGER.error("HTTP route {} failed", route.path(), cause);
        return Response.error(500, route.path() + " failed: " + cause + " (stack trace in the game log)");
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
