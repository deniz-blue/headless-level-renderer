package blue.deniz.headlessrenderer.server.mcp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Base64;
import java.util.List;

public record ToolResult(List<JsonObject> content, boolean isError) {
    private static final Gson JSON = new GsonBuilder().serializeSpecialFloatingPointValues().disableHtmlEscaping().create();

    public static ToolResult text(String text) {
        return new ToolResult(List.of(textContent(text)), false);
    }

    public static ToolResult json(Object value) {
        return text(JSON.toJson(value));
    }

    public static ToolResult error(String message) {
        return new ToolResult(List.of(textContent(message)), true);
    }

    public static ToolResult pngWithText(byte[] png, String text) {
        JsonObject image = new JsonObject();
        image.addProperty("type", "image");
        image.addProperty("data", Base64.getEncoder().encodeToString(png));
        image.addProperty("mimeType", "image/png");
        return new ToolResult(List.of(image, textContent(text)), false);
    }

    JsonObject toJson() {
        JsonObject result = new JsonObject();
        JsonArray items = new JsonArray();
        content.forEach(items::add);
        result.add("content", items);
        result.addProperty("isError", isError);
        return result;
    }

    private static JsonObject textContent(String text) {
        JsonObject item = new JsonObject();
        item.addProperty("type", "text");
        item.addProperty("text", text);
        return item;
    }
}
