package lt.tsx.headlessmc.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;

public final class SessionRoutes {
    private static final String SESSION_PARAMETER = "session";

    private record NoParameters() {
    }

    private final SessionDirectory sessions;
    private final Registered registered;
    private final ExecutorService reads = Executors.newVirtualThreadPerTaskExecutor();

    public SessionRoutes(SessionDirectory sessions, Registered registered) {
        this.sessions = sessions;
        this.registered = registered;
    }

    public List<Route> routes() {
        List<Route> routes = new ArrayList<>();
        for (Class<? extends Key<?>> key : sorted(registered.keys())) {
            routes.add(Route.get(snakeCase(key.getSimpleName()), description(key), withSession(QueryRecord.schema(key)), query -> read(key, query)));
        }
        List<Route> listed = new ArrayList<>(routes);
        Route index = Route.get("", "The routes, with their parameters, and every session with the reads it supports.", RecordJson.recordSchema(NoParameters.class),
            query -> CompletableFuture.completedFuture(Response.json(index(listed))));
        listed.add(index);
        routes.add(index);
        return routes;
    }

    private JsonObject index(List<Route> routes) {
        JsonObject index = new JsonObject();
        index.add("sessions", listSessions());
        JsonArray list = new JsonArray();
        routes.stream().sorted(Comparator.comparing(Route::path)).forEach(route -> list.add(route.toJson()));
        index.add("routes", list);
        return index;
    }

    private Session session(Optional<String> name) {
        if (name.isPresent()) {
            return sessions.find(name.get()).orElseThrow(() -> new RequestFailure(404, "no session named " + name.get() + "; sessions: " + sessions.names()));
        }
        List<String> names = sessions.names();
        if (names.size() > 1) throw new RequestFailure(SESSION_PARAMETER + " is required; sessions: " + names);
        if (names.isEmpty()) throw new RequestFailure(404, "there is no session yet");
        return sessions.find(names.getFirst()).orElseThrow(() -> new RequestFailure(404, "the session closed"));
    }

    private CompletableFuture<Response> read(Class<? extends Key<?>> type, Map<String, String> parameters) {
        Map<String, String> query = new HashMap<>(parameters);
        Session session = session(Optional.ofNullable(query.remove(SESSION_PARAMETER)));
        Key<?> key = (Key<?>) RecordJson.recordFromJson(QueryRecord.toJson(type, query), type);
        return CompletableFuture.supplyAsync(() -> response(session.read(key)), reads);
    }

    private static Response response(Object value) {
        if (value instanceof Image image) return Response.png(PngEncoding.encode(image), image.width() + "x" + image.height());
        return Response.json(RecordJson.toJson(value));
    }

    private JsonArray listSessions() {
        JsonArray list = new JsonArray();
        for (String name : sessions.names()) {
            Registered supported = sessions.find(name).orElseThrow().registered();
            JsonObject entry = new JsonObject();
            entry.addProperty("name", name);
            entry.add("reads", RecordJson.toJson(sorted(supported.keys()).stream().map(type -> snakeCase(type.getSimpleName())).toList()));
            list.add(entry);
        }
        return list;
    }

    private static JsonObject withSession(JsonObject schema) {
        JsonObject properties = new JsonObject();
        properties.add(SESSION_PARAMETER, sessionSchema());
        schema.getAsJsonObject("properties").entrySet().forEach(entry -> properties.add(entry.getKey(), entry.getValue()));
        schema.add("properties", properties);
        return schema;
    }

    private static JsonObject sessionSchema() {
        return RecordJson.schema(String.class, "session name, as GET / lists them; may be left out while there is only one session");
    }

    private static String description(Class<?> type) {
        Description description = type.getAnnotation(Description.class);
        return description != null ? description.value() : type.getSimpleName();
    }

    static String snakeCase(String name) {
        return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    private static <T extends Class<?>> List<T> sorted(Collection<T> types) {
        return types.stream().sorted(Comparator.comparing(Class::getSimpleName)).toList();
    }
}
