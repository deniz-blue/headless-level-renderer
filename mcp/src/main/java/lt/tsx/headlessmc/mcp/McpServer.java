package lt.tsx.headlessmc.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class McpServer {
    public static final String PORT_PROPERTY = "headlessmc.mcp.port";
    public static final String TOKEN_FILE = "mcp-token";
    public static final String PATH = "/mcp";
    private static final Logger LOGGER = LoggerFactory.getLogger(McpServer.class);
    private static final int MAX_BODY_BYTES = 1 << 20;
    private static final int HTTP_THREADS = 4;

    private final HttpServer http;
    private final ExecutorService threads = Executors.newFixedThreadPool(HTTP_THREADS, Thread.ofPlatform().name("MCP HTTP ", 1).daemon().factory());
    private final McpToken token;
    private final McpMessages messages;

    private McpServer(HttpServer http, McpToken token, McpMessages messages) {
        this.http = http;
        this.token = token;
        this.messages = messages;
    }

    public static McpServer start(int port, Path tokenFile, List<McpTool> tools, String version) throws IOException {
        McpToken token = McpToken.readOrCreate(tokenFile);
        HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 0);
        McpServer endpoint = new McpServer(http, token, new McpMessages(tools, version));
        http.setExecutor(endpoint.threads);
        http.createContext(PATH, endpoint::handle);
        http.start();
        return endpoint;
    }

    public void stop() {
        http.stop(0);
        threads.shutdownNow();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            Optional<Refusal> refusal = refusal(exchange);
            if (refusal.isPresent()) {
                if (refusal.get().status() == 405) exchange.getResponseHeaders().add("Allow", "POST");
                send(exchange, refusal.get().status(), plainError(refusal.get().message()));
                return;
            }
            JsonElement body = parseBody(exchange.getRequestBody());
            if (body == null || !body.isJsonObject()) {
                send(exchange, 400, McpMessages.error(JsonNull.INSTANCE, -32700, "the body must be one JSON-RPC message object").toString());
                return;
            }
            messages.answer(body.getAsJsonObject()).whenCompleteAsync((answer, failure) -> reply(exchange, answer, failure), threads);
        } catch (RuntimeException e) {
            LOGGER.error("MCP request failed", e);
            send(exchange, 500, plainError("internal error, see the server log"));
        }
    }

    private record Refusal(int status, String message) {
    }

    private Optional<Refusal> refusal(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && !isLoopbackOrigin(origin)) return Optional.of(new Refusal(403, "origin not allowed: " + origin));
        if (!token.matchesAuthorizationHeader(exchange.getRequestHeaders().getFirst("Authorization"))) return Optional.of(new Refusal(401, "missing or wrong bearer token"));
        if (!exchange.getRequestMethod().equals("POST")) return Optional.of(new Refusal(405, "only POST is served; there is no event stream"));
        String version = exchange.getRequestHeaders().getFirst("MCP-Protocol-Version");
        if (version != null && !McpMessages.PROTOCOL_VERSIONS.contains(version)) return Optional.of(new Refusal(400, "unsupported MCP-Protocol-Version " + version));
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

    private static JsonElement parseBody(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) return null;
        try {
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
        } catch (JsonParseException e) {
            return null;
        }
    }

    private void reply(HttpExchange exchange, Optional<JsonObject> answer, Throwable failure) {
        try {
            if (failure != null) {
                LOGGER.error("MCP request failed", failure);
                send(exchange, 500, plainError("internal error, see the server log"));
            } else if (answer.isEmpty()) {
                exchange.sendResponseHeaders(202, -1);
                exchange.close();
            } else {
                send(exchange, 200, answer.get().toString());
            }
        } catch (IOException e) {
            LOGGER.warn("MCP answer could not be sent: {}", e.toString());
        }
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String plainError(String message) {
        JsonObject error = new JsonObject();
        error.addProperty("error", message);
        return error.toString();
    }
}
