package lt.tsx.hlr.companion.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lt.tsx.hlr.api.PngEncoding;
import lt.tsx.hlr.api.ViewableLevel;
import lt.tsx.hlr.api.ViewableLevels;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CompanionRoutes implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(CompanionRoutes.class);
    private static final String INDEX_PATH = "/";
    private static final String PICTURE_PATH = "/picture";
    private static final String SESSION_PARAMETER = "session";

    private final ViewableLevels levels;
    private final ExecutorService encoders = Executors.newVirtualThreadPerTaskExecutor();

    CompanionRoutes(ViewableLevels levels) {
        this.levels = levels;
    }

    CompletableFuture<Response> answer(IncomingRequest request) {
        String path = request.path();
        if (!path.equals(INDEX_PATH) && !path.equals(PICTURE_PATH)) {
            return CompletableFuture.completedFuture(Response.error(404, "no route " + path + "; routes are " + INDEX_PATH + " and " + PICTURE_PATH));
        }
        if (!request.method().equals("GET")) {
            return CompletableFuture.completedFuture(Response.error(405, path + " answers GET").withHeader("Allow", "GET"));
        }
        try {
            Map<String, String> query = query(request.rawQuery());
            CompletableFuture<Response> response = path.equals(INDEX_PATH) ? CompletableFuture.completedFuture(index()) : picture(query);
            return response.handle((answer, failure) -> failure == null ? answer : failed(path, failure));
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(failed(path, e));
        }
    }

    @Override
    public void close() {
        encoders.shutdownNow();
    }

    private Response index() {
        JsonArray sessions = new JsonArray();
        for (String name : levels.ids()) {
            JsonObject session = new JsonObject();
            session.addProperty("name", name);
            sessions.add(session);
        }
        JsonObject index = new JsonObject();
        index.add("sessions", sessions);
        return Response.json(index);
    }

    private CompletableFuture<Response> picture(Map<String, String> parameters) {
        Map<String, String> query = new HashMap<>(parameters);
        ViewableLevel level = level(Optional.ofNullable(query.remove(SESSION_PARAMETER)));
        PictureRequest request = PictureRequest.fromQuery(query);
        return LevelPicture.take(level, request).thenApplyAsync(
            image -> Response.png(PngEncoding.encode(image), image.width() + "x" + image.height()), encoders
        );
    }

    private ViewableLevel level(Optional<String> name) {
        if (name.isPresent()) {
            return levels.find(name.get()).orElseThrow(() -> new RequestFailure(404, "no session named " + name.get() + "; sessions: " + levels.ids()));
        }
        List<String> names = levels.ids();
        if (names.size() > 1) throw new RequestFailure(SESSION_PARAMETER + " is required; sessions: " + names);
        if (names.isEmpty()) throw new RequestFailure(404, "there is no session yet");
        return levels.find(names.getFirst()).orElseThrow(() -> new RequestFailure(404, "the session closed"));
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> query = new HashMap<>();
        if (raw == null || raw.isEmpty()) return query;
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            String name = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
            String value = equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            if (query.put(name, value) != null) throw new RequestFailure("parameter " + name + " is given twice");
        }
        return query;
    }

    private static Response failed(String path, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause() : failure;
        if (cause instanceof RequestFailure request) return Response.error(request.status(), request.getMessage());
        if (cause instanceof IllegalArgumentException) return Response.error(400, cause.getMessage());
        LOGGER.error("Route {} failed", path, cause);
        return Response.error(500, path + " failed: " + cause + " (stack trace in the game log)");
    }
}
