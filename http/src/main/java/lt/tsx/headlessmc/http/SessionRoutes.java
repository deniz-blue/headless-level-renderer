package lt.tsx.headlessmc.http;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;

public final class SessionRoutes {
    private static final String SESSION_PARAMETER = "session";
    private static final int EVENTS_PER_SESSION = 2048;
    private static final int MAX_EVENT_CHARACTERS = 8192;
    private static final int MAX_EVENTS_PER_READ = 500;

    @Description("Events a session received since it was first named in a request, from a ring of 2048 per session; dropped counts events lost from the ring")
    record EventsQuery(
        @Description("cursor; 0 for the oldest kept event, then the returned next") @Default("0") int since,
        @Description("most events to read, 1..500") @Default("100") int limit,
        @Description("event type names to keep from the page, separated by commas") Optional<String> types
    ) {
        EventsQuery {
            if (since < 0) throw new IllegalArgumentException("since must be 0 or more");
            if (limit < 1 || limit > MAX_EVENTS_PER_READ) throw new IllegalArgumentException("limit must be within 1.." + MAX_EVENTS_PER_READ);
        }
    }

    private final SessionDirectory sessions;
    private final Registered registered;
    private final Map<Session, EventRing<String>> events = Collections.synchronizedMap(new WeakHashMap<>());
    private final ExecutorService reads = Executors.newVirtualThreadPerTaskExecutor();

    public SessionRoutes(SessionDirectory sessions, Registered registered) {
        this.sessions = sessions;
        this.registered = registered;
    }

    public List<Route> routes(List<Route> adapterRoutes) {
        List<Route> routes = new ArrayList<>(adapterRoutes);
        for (Class<? extends Action<?>> action : sorted(registered.actions())) {
            routes.add(Route.post(snakeCase(action.getSimpleName()), description(action), withSession(RecordJson.recordSchema(action)), request -> perform(action, request)));
        }
        for (Class<? extends Key<?>> key : sorted(registered.keys())) {
            routes.add(Route.get(snakeCase(key.getSimpleName()), description(key), withSession(QueryRecord.schema(key)), request -> read(key, request)));
        }
        routes.add(Route.get("events", description(EventsQuery.class), withSession(QueryRecord.schema(EventsQuery.class)), this::readEvents));
        List<Route> listed = new ArrayList<>(routes);
        Route index = Route.get("", "The routes, with their parameters, and every session with the actions, reads and events it supports.", InputSchema.object().build(),
            request -> CompletableFuture.completedFuture(Response.json(index(listed))));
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
            Session session = sessions.find(name.get()).orElseThrow(() -> new RequestFailure(404, "no session named " + name.get() + "; sessions: " + sessions.names()));
            return recording(session);
        }
        List<String> names = sessions.names();
        if (names.size() > 1) throw new RequestFailure(SESSION_PARAMETER + " is required; sessions: " + names);
        if (names.isEmpty()) throw new RequestFailure(404, "there is no session yet");
        return recording(sessions.find(names.getFirst()).orElseThrow(() -> new RequestFailure(404, "the session closed")));
    }

    private Session recording(Session session) {
        events.computeIfAbsent(session, this::recordEvents);
        return session;
    }

    private CompletableFuture<Response> perform(Class<? extends Action<?>> type, Request request) {
        JsonObject body = request.body().deepCopy();
        Session session = session(sessionNamed(body.remove(SESSION_PARAMETER)));
        Action<?> action = (Action<?>) RecordJson.recordFromJson(body, type);
        return session.perform(action).toCompletableFuture().thenApply(SessionRoutes::response);
    }

    private CompletableFuture<Response> read(Class<? extends Key<?>> type, Request request) {
        Map<String, String> query = new HashMap<>(request.query());
        Session session = session(Optional.ofNullable(query.remove(SESSION_PARAMETER)));
        Key<?> key = (Key<?>) RecordJson.recordFromJson(QueryRecord.toJson(type, query), type);
        return CompletableFuture.supplyAsync(() -> response(session.read(key)), reads);
    }

    private CompletableFuture<Response> readEvents(Request request) {
        Map<String, String> query = new HashMap<>(request.query());
        Session session = session(Optional.ofNullable(query.remove(SESSION_PARAMETER)));
        EventsQuery parameters = (EventsQuery) RecordJson.recordFromJson(QueryRecord.toJson(EventsQuery.class, query), EventsQuery.class);
        Set<String> types = parameters.types().map(list -> Set.of(list.split(","))).orElse(Set.of());
        EventRing.Page<String> page = events.get(session).read(parameters.since(), parameters.limit());
        JsonArray items = new JsonArray();
        for (String item : page.items()) {
            JsonObject event = JsonParser.parseString(item).getAsJsonObject();
            if (types.isEmpty() || types.contains(event.get("type").getAsString())) items.add(event);
        }
        JsonObject result = new JsonObject();
        result.add("events", items);
        result.addProperty("next", page.next());
        result.addProperty("dropped", page.dropped());
        return CompletableFuture.completedFuture(Response.json(result));
    }

    private static Optional<String> sessionNamed(JsonElement name) {
        if (name == null || name.isJsonNull()) return Optional.empty();
        if (!name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString()) throw new RequestFailure(SESSION_PARAMETER + " must be a string");
        return Optional.of(name.getAsString());
    }

    private static Response response(Object value) {
        if (value instanceof Image image) return Response.png(PngEncoding.encode(image), image.width() + "x" + image.height());
        if (value == null) {
            JsonObject done = new JsonObject();
            done.addProperty("done", true);
            return Response.json(done);
        }
        return Response.json(RecordJson.toJson(value));
    }

    private JsonArray listSessions() {
        JsonArray list = new JsonArray();
        for (String name : sessions.names()) {
            Registered supported = sessions.find(name).orElseThrow().registered();
            JsonObject entry = new JsonObject();
            entry.addProperty("name", name);
            entry.add("actions", RecordJson.toJson(sorted(supported.actions()).stream().map(type -> snakeCase(type.getSimpleName())).toList()));
            entry.add("reads", RecordJson.toJson(sorted(supported.keys()).stream().map(type -> snakeCase(type.getSimpleName())).toList()));
            entry.add("events", RecordJson.toJson(sorted(supported.events()).stream().map(Class::getSimpleName).toList()));
            list.add(entry);
        }
        return list;
    }

    private EventRing<String> recordEvents(Session session) {
        EventRing<String> ring = new EventRing<>(EVENTS_PER_SESSION);
        for (Class<? extends Event> type : session.registered().events()) {
            session.subscribe(type, event -> ring.add(eventJson(event)));
        }
        return ring;
    }

    static String eventJson(Event event) {
        JsonObject json = new JsonObject();
        json.addProperty("type", event.getClass().getSimpleName());
        RecordJson.toJson(event).getAsJsonObject().entrySet().forEach(entry -> json.add(entry.getKey(), entry.getValue()));
        String text = json.toString();
        if (text.length() <= MAX_EVENT_CHARACTERS) return text;
        JsonObject shortened = new JsonObject();
        json.entrySet().stream().filter(entry -> entry.getValue().isJsonPrimitive()).forEach(entry -> shortened.add(entry.getKey(), entry.getValue()));
        shortened.addProperty("omitted", text.length() + " characters");
        return shortened.toString();
    }

    private static JsonObject withSession(JsonObject schema) {
        JsonObject properties = new JsonObject();
        properties.add(SESSION_PARAMETER, sessionSchema());
        schema.getAsJsonObject("properties").entrySet().forEach(entry -> properties.add(entry.getKey(), entry.getValue()));
        schema.add("properties", properties);
        return schema;
    }

    private static JsonObject sessionSchema() {
        return InputSchema.string("session name, as GET / lists them; may be left out while there is only one session");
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
