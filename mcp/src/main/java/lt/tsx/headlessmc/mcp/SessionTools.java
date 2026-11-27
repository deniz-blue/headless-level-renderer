package lt.tsx.headlessmc.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;

public final class SessionTools {
    private static final String SESSION_ARGUMENT = "session";
    private static final int EVENTS_PER_SESSION = 2048;
    private static final int MAX_EVENT_CHARACTERS = 8192;
    private static final int MAX_EVENTS_PER_READ = 500;
    private static final int DEFAULT_EVENTS_PER_READ = 100;

    private final SessionDirectory sessions;
    private final Registered registered;
    private final Map<Session, EventRing<String>> events = Collections.synchronizedMap(new WeakHashMap<>());
    private final ExecutorService reads = Executors.newVirtualThreadPerTaskExecutor();

    public SessionTools(SessionDirectory sessions, Registered registered) {
        this.sessions = sessions;
        this.registered = registered;
    }

    public List<McpTool> tools() {
        List<McpTool> tools = new ArrayList<>();
        for (Class<? extends Action<?>> action : sorted(registered.actions())) {
            tools.add(new McpTool(snakeCase(action.getSimpleName()), description(action), schemaWithSession(action), arguments -> perform(action, arguments)));
        }
        for (Class<? extends Key<?>> key : sorted(registered.keys())) {
            tools.add(new McpTool("read_" + snakeCase(key.getSimpleName()), description(key), schemaWithSession(key), arguments -> read(key, arguments)));
        }
        tools.add(new McpTool("read_events", eventsDescription(), eventsSchema(), this::readEvents));
        tools.add(new McpTool("list_sessions", "Every session with the actions, reads and events it supports.", InputSchema.object().build(),
            arguments -> CompletableFuture.completedFuture(ToolResult.text(listSessions().toString()))));
        return tools;
    }

    private Session session(ToolArguments arguments) {
        String name = arguments.string(SESSION_ARGUMENT);
        Session session = sessions.find(name).orElseThrow(() -> new ToolFailure("no session named " + name + "; sessions: " + sessions.names()));
        events.computeIfAbsent(session, this::recordEvents);
        return session;
    }

    private CompletableFuture<ToolResult> perform(Class<? extends Action<?>> type, ToolArguments arguments) {
        Session session = session(arguments);
        Action<?> action = (Action<?>) RecordJson.recordFromJson(withoutSession(arguments), type);
        return session.perform(action).toCompletableFuture().thenApply(this::result);
    }

    private CompletableFuture<ToolResult> read(Class<? extends Key<?>> type, ToolArguments arguments) {
        Session session = session(arguments);
        Key<?> key = (Key<?>) RecordJson.recordFromJson(withoutSession(arguments), type);
        return CompletableFuture.supplyAsync(() -> result(session.read(key)), reads);
    }

    private ToolResult result(Object value) {
        if (value == null) return ToolResult.text("done");
        if (value instanceof Image image) {
            return ToolResult.pngWithText(PngEncoding.encode(image), image.width() + "x" + image.height());
        }
        return ToolResult.text(RecordJson.toJson(value).toString());
    }

    private JsonArray listSessions() {
        JsonArray list = new JsonArray();
        for (String name : sessions.names()) {
            Registered supported = sessions.find(name).orElseThrow().registered();
            JsonObject entry = new JsonObject();
            entry.addProperty("name", name);
            entry.add("actions", RecordJson.toJson(sorted(supported.actions()).stream().map(Class::getSimpleName).toList()));
            entry.add("keys", RecordJson.toJson(sorted(supported.keys()).stream().map(Class::getSimpleName).toList()));
            entry.add("events", RecordJson.toJson(sorted(supported.events()).stream().map(Class::getSimpleName).toList()));
            list.add(entry);
        }
        return list;
    }

    private CompletableFuture<ToolResult> readEvents(ToolArguments arguments) {
        Session session = session(arguments);
        long since = arguments.optionalInteger("since", 0, Integer.MAX_VALUE).orElse(0);
        int limit = arguments.optionalInteger("limit", 1, MAX_EVENTS_PER_READ).orElse(DEFAULT_EVENTS_PER_READ);
        Set<String> types = Set.copyOf(arguments.strings("types"));
        EventRing.Page<String> page = events.get(session).read(since, limit);
        JsonArray items = new JsonArray();
        for (String item : page.items()) {
            JsonObject event = JsonParser.parseString(item).getAsJsonObject();
            if (types.isEmpty() || types.contains(event.get("type").getAsString())) items.add(event);
        }
        JsonObject result = new JsonObject();
        result.add("events", items);
        result.addProperty("next", page.next());
        result.addProperty("dropped", page.dropped());
        return CompletableFuture.completedFuture(ToolResult.text(result.toString()));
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

    private static JsonElement withoutSession(ToolArguments arguments) {
        JsonObject json = arguments.asJson();
        json.remove(SESSION_ARGUMENT);
        return json;
    }

    private static JsonObject schemaWithSession(Class<?> type) {
        JsonObject schema = RecordJson.recordSchema(type);
        JsonObject properties = new JsonObject();
        properties.add(SESSION_ARGUMENT, sessionSchema());
        schema.getAsJsonObject("properties").entrySet().forEach(entry -> properties.add(entry.getKey(), entry.getValue()));
        schema.add("properties", properties);
        JsonArray required = new JsonArray();
        required.add(SESSION_ARGUMENT);
        if (schema.has("required")) required.addAll(schema.getAsJsonArray("required"));
        schema.add("required", required);
        return schema;
    }

    private static JsonObject sessionSchema() {
        return InputSchema.string("session name, as list_sessions shows it");
    }

    private JsonObject eventsSchema() {
        return InputSchema.object()
            .required(SESSION_ARGUMENT, sessionSchema())
            .optional("since", InputSchema.integer("cursor; 0 for the oldest kept event, then the returned next", 0, Integer.MAX_VALUE))
            .optional("limit", InputSchema.integer("most events to read, default " + DEFAULT_EVENTS_PER_READ, 1, MAX_EVENTS_PER_READ))
            .optional("types", InputSchema.arrayOf("event types to keep from the page, by name", InputSchema.oneOf("event type", sorted(registered.events()).stream().map(Class::getSimpleName).toList())))
            .build();
    }

    private static String eventsDescription() {
        return "Events a session received since it was first named in a tool call, from a ring of " + EVENTS_PER_SESSION
            + " per session. Pass the returned next as since to continue; dropped counts events lost from the ring. Events over "
            + MAX_EVENT_CHARACTERS + " characters keep only their plain fields and an omitted note. types filters the page after it is read.";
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
