package blue.deniz.headlessrenderer.server.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.slf4j.Logger;

final class McpToolCatalog {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Map<String, McpTool> byName = new LinkedHashMap<>();

    McpToolCatalog(List<McpTool> tools) {
        tools.forEach(tool -> byName.put(tool.name(), tool));
    }

    JsonArray list() {
        JsonArray tools = new JsonArray();
        byName.values().forEach(tool -> tools.add(tool.toJson()));
        return tools;
    }

    Optional<CompletableFuture<JsonObject>> call(String name, JsonObject arguments) {
        McpTool tool = byName.get(name);
        if (tool == null) return Optional.empty();
        CompletableFuture<ToolResult> result;
        try {
            result = tool.handler().call(new ToolArguments(arguments));
        } catch (RuntimeException e) {
            result = CompletableFuture.failedFuture(e);
        }
        return Optional.of(result.exceptionally(failure -> toolError(name, failure)).thenApply(ToolResult::toJson));
    }

    private static ToolResult toolError(String tool, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof ToolFailure || cause instanceof IllegalArgumentException) return ToolResult.error(cause.getMessage());
        LOGGER.error("MCP tool {} failed", tool, cause);
        return ToolResult.error(tool + " failed: " + cause + " (stack trace in the server log)");
    }
}
