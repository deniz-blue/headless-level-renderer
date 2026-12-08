package lt.tsx.headlessmc.http;

import com.google.gson.JsonObject;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public record Route(String path, String description, JsonObject querySchema, Handler handler) {
    @FunctionalInterface
    public interface Handler {
        CompletableFuture<Response> handle(Map<String, String> query);
    }

    public static Route get(String path, String description, JsonObject querySchema, Handler handler) {
        return new Route("/" + path, description, querySchema, handler);
    }

    JsonObject toJson() {
        JsonObject route = new JsonObject();
        route.addProperty("method", "GET");
        route.addProperty("path", path);
        route.addProperty("description", description);
        route.add("query", querySchema);
        return route;
    }
}
