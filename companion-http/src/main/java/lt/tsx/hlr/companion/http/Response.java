package lt.tsx.hlr.companion.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

record Response(int status, String contentType, byte[] body, Map<String, String> headers) {
    private static final Gson JSON = new GsonBuilder().serializeSpecialFloatingPointValues().disableHtmlEscaping().create();
    private static final Map<Integer, String> REASONS = Map.of(
        200, "OK", 400, "Bad Request", 401, "Unauthorized", 403, "Forbidden", 404, "Not Found",
        405, "Method Not Allowed", 431, "Request Header Fields Too Large", 500, "Internal Server Error", 503, "Service Unavailable"
    );

    static Response json(JsonElement value) {
        return json(200, value);
    }

    static Response json(int status, JsonElement value) {
        return new Response(status, "application/json", JSON.toJson(value).getBytes(StandardCharsets.UTF_8), Map.of());
    }

    static Response png(byte[] png, String size) {
        return new Response(200, "image/png", png, Map.of("X-Image-Size", size));
    }

    static Response error(int status, String message) {
        JsonObject error = new JsonObject();
        error.addProperty("error", message);
        return json(status, error);
    }

    Response withHeader(String name, String value) {
        Map<String, String> all = new HashMap<>(headers);
        all.put(name, value);
        return new Response(status, contentType, body, all);
    }

    void write(OutputStream output) throws IOException {
        StringBuilder head = new StringBuilder("HTTP/1.1 ").append(status).append(' ').append(REASONS.getOrDefault(status, "Status")).append("\r\n");
        head.append("Content-Type: ").append(contentType).append("\r\n");
        head.append("Content-Length: ").append(body.length).append("\r\n");
        head.append("Connection: close\r\n");
        headers.forEach((name, value) -> head.append(name).append(": ").append(value).append("\r\n"));
        head.append("\r\n");
        output.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
        output.write(body);
        output.flush();
    }
}
