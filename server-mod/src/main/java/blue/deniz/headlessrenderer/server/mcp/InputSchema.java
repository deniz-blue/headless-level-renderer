package blue.deniz.headlessrenderer.server.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;

public final class InputSchema {
    private final JsonObject properties = new JsonObject();
    private final JsonArray required = new JsonArray();

    public static InputSchema object() {
        return new InputSchema();
    }

    public InputSchema required(String name, JsonObject schema) {
        properties.add(name, schema);
        required.add(name);
        return this;
    }

    public InputSchema optional(String name, JsonObject schema) {
        properties.add(name, schema);
        return this;
    }

    public JsonObject build() {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        if (!required.isEmpty()) schema.add("required", required);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    public static JsonObject string(String description) {
        return typed("string", description);
    }

    public static JsonObject number(String description) {
        return typed("number", description);
    }

    public static JsonObject integer(String description, int min, int max) {
        JsonObject schema = typed("integer", description);
        schema.addProperty("minimum", min);
        schema.addProperty("maximum", max);
        return schema;
    }

    public static JsonObject bool(String description) {
        return typed("boolean", description);
    }

    public static JsonObject oneOf(String description, List<String> values) {
        JsonObject schema = string(description);
        JsonArray allowed = new JsonArray();
        values.forEach(allowed::add);
        schema.add("enum", allowed);
        return schema;
    }

    public static JsonObject arrayOf(String description, JsonElement items) {
        JsonObject schema = typed("array", description);
        schema.add("items", items);
        return schema;
    }

    private static JsonObject typed(String type, String description) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", type);
        schema.addProperty("description", description);
        return schema;
    }
}
