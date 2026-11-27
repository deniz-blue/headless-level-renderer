package lt.tsx.headlessmc.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class McpMessages {
    static final List<String> PROTOCOL_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26");
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMS = -32602;
    private static final int INVALID_REQUEST = -32600;

    private static final Logger LOGGER = LoggerFactory.getLogger(McpMessages.class);

    private final Map<String, McpTool> tools = new LinkedHashMap<>();
    private final String serverVersion;

    McpMessages(List<McpTool> tools, String serverVersion) {
        tools.forEach(tool -> this.tools.put(tool.name(), tool));
        this.serverVersion = serverVersion;
    }

    CompletableFuture<Optional<JsonObject>> answer(JsonObject message) {
        if (!message.has("id")) return CompletableFuture.completedFuture(Optional.empty());
        JsonElement id = message.get("id");
        if (!message.has("method") || !message.get("method").isJsonPrimitive()) return done(error(id, INVALID_REQUEST, "a request needs a method"));
        JsonObject params = message.has("params") && message.get("params").isJsonObject() ? message.getAsJsonObject("params") : new JsonObject();
        return switch (message.get("method").getAsString()) {
            case "initialize" -> done(result(id, initializeResult(params)));
            case "ping" -> done(result(id, new JsonObject()));
            case "tools/list" -> done(result(id, toolList()));
            case "tools/call" -> callTool(id, params);
            default -> done(error(id, METHOD_NOT_FOUND, "unknown method " + message.get("method").getAsString()));
        };
    }

    private JsonObject initializeResult(JsonObject params) {
        String requested = params.has("protocolVersion") ? params.get("protocolVersion").getAsString() : "";
        JsonObject result = new JsonObject();
        result.addProperty("protocolVersion", PROTOCOL_VERSIONS.contains(requested) ? requested : PROTOCOL_VERSIONS.getFirst());
        JsonObject capabilities = new JsonObject();
        capabilities.add("tools", new JsonObject());
        result.add("capabilities", capabilities);
        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", "headlessmc");
        serverInfo.addProperty("version", serverVersion);
        result.add("serverInfo", serverInfo);
        return result;
    }

    private JsonObject toolList() {
        JsonArray list = new JsonArray();
        tools.values().forEach(tool -> list.add(tool.toJson()));
        JsonObject result = new JsonObject();
        result.add("tools", list);
        return result;
    }

    private CompletableFuture<Optional<JsonObject>> callTool(JsonElement id, JsonObject params) {
        if (!params.has("name") || !params.get("name").isJsonPrimitive()) return done(error(id, INVALID_PARAMS, "tools/call needs a tool name"));
        String name = params.get("name").getAsString();
        JsonObject arguments = params.has("arguments") && params.get("arguments").isJsonObject() ? params.getAsJsonObject("arguments") : new JsonObject();
        McpTool tool = tools.get(name);
        if (tool == null) return done(error(id, INVALID_PARAMS, "unknown tool " + name));
        CompletableFuture<ToolResult> called;
        try {
            called = tool.handler().call(new ToolArguments(arguments));
        } catch (RuntimeException e) {
            called = CompletableFuture.failedFuture(e);
        }
        return called.exceptionally(failure -> toolError(name, failure)).thenApply(value -> Optional.of(result(id, value.toJson())));
    }

    private static ToolResult toolError(String tool, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof ToolFailure || cause instanceof IllegalArgumentException) return ToolResult.error(cause.getMessage());
        LOGGER.error("MCP tool {} failed", tool, cause);
        return ToolResult.error(tool + " failed: " + cause + " (stack trace in the server log)");
    }

    private static CompletableFuture<Optional<JsonObject>> done(JsonObject answer) {
        return CompletableFuture.completedFuture(Optional.of(answer));
    }

    private static JsonObject result(JsonElement id, JsonObject result) {
        JsonObject answer = envelope(id);
        answer.add("result", result);
        return answer;
    }

    static JsonObject error(JsonElement id, int code, String message) {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        JsonObject answer = envelope(id);
        answer.add("error", error);
        return answer;
    }

    private static JsonObject envelope(JsonElement id) {
        JsonObject answer = new JsonObject();
        answer.addProperty("jsonrpc", "2.0");
        answer.add("id", id);
        return answer;
    }
}
