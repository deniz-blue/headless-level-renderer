package lt.tsx.headlessmc.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public record Response(int status, String contentType, byte[] body, Map<String, String> headers) {
    private static final Gson JSON = new GsonBuilder().serializeSpecialFloatingPointValues().disableHtmlEscaping().create();

    public static Response json(JsonElement value) {
        return json(200, value);
    }

    public static Response json(int status, JsonElement value) {
        return new Response(status, "application/json", JSON.toJson(value).getBytes(StandardCharsets.UTF_8), Map.of());
    }

    public static Response png(byte[] png, String size) {
        return new Response(200, "image/png", png, Map.of("X-Image-Size", size));
    }

    public static Response error(int status, String message) {
        JsonObject error = new JsonObject();
        error.addProperty("error", message);
        return json(status, error);
    }
}
