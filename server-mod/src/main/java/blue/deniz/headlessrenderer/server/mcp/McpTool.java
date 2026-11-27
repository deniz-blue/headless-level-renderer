package blue.deniz.headlessrenderer.server.mcp;

import com.google.gson.JsonObject;
import java.util.concurrent.CompletableFuture;

public record McpTool(String name, String description, JsonObject inputSchema, Handler handler) {
    @FunctionalInterface
    public interface Handler {
        CompletableFuture<ToolResult> call(ToolArguments arguments);
    }

    JsonObject toJson() {
        JsonObject tool = new JsonObject();
        tool.addProperty("name", name);
        tool.addProperty("description", description);
        tool.add("inputSchema", inputSchema);
        return tool;
    }
}
