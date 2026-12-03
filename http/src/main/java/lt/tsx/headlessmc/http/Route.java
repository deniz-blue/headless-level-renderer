package lt.tsx.headlessmc.http;

import com.google.gson.JsonObject;
import java.util.concurrent.CompletableFuture;

public record Route(Method method, String path, String description, JsonObject input, Handler handler) {
    public enum Method { GET, POST }

    @FunctionalInterface
    public interface Handler {
        CompletableFuture<Response> handle(Request request);
    }

    public static Route post(String path, String description, JsonObject bodySchema, Handler handler) {
        return new Route(Method.POST, "/" + path, description, bodySchema, handler);
    }

    public static Route get(String path, String description, JsonObject querySchema, Handler handler) {
        return new Route(Method.GET, "/" + path, description, querySchema, handler);
    }

    JsonObject toJson() {
        JsonObject route = new JsonObject();
        route.addProperty("method", method.name());
        route.addProperty("path", path);
        route.addProperty("description", description);
        route.add(method == Method.GET ? "query" : "body", input);
        return route;
    }
}
