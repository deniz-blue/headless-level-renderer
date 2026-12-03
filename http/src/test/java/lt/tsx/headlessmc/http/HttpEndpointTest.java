package lt.tsx.headlessmc.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.api.Subscription;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HttpEndpointTest {
    @Description("Repeats a text")
    record Say(String text) implements Action<String> {
    }

    @Description("Does nothing")
    record Nothing() implements Action<Void> {
    }

    @Description("A picture")
    record Snapshot(Optional<Spot> spot, @Default("2") int width, @Default("1") int height) implements Key<Image> {
    }

    record Spot(double x, double y) {
    }

    record Count() implements Key<Integer> {
    }

    record Heard(String text) implements Event {
    }

    private static final class FakeSession implements Session {
        private final String name;
        private final Registered registered = new Registered(Set.of(Say.class, Nothing.class), Set.of(Snapshot.class, Count.class), Set.of(Heard.class));
        private Consumer<Object> listener = event -> { };

        FakeSession(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <R> CompletionStage<R> perform(Action<R> action) {
            if (action instanceof Say say) {
                listener.accept(new Heard(say.text()));
                return CompletableFuture.completedFuture((R) (name + " says " + say.text()));
            }
            return CompletableFuture.completedFuture(null);
        }

        @SuppressWarnings("unchecked")
        @Override
        public <V> V read(Key<V> key) {
            if (key instanceof Snapshot snapshot) return (V) new Image(snapshot.width(), snapshot.height(), new byte[snapshot.width() * snapshot.height() * 4]);
            return (V) Integer.valueOf(7);
        }

        @SuppressWarnings("unchecked")
        @Override
        public <E extends Event> Subscription subscribe(Class<E> event, Consumer<? super E> listener) {
            this.listener = (Consumer<Object>) listener;
            return () -> { };
        }

        @Override
        public <T> Optional<T> unwrap(Class<T> type) {
            return Optional.empty();
        }

        @Override
        public Registered registered() {
            return registered;
        }
    }

    @TempDir
    Path folder;
    private final List<FakeSession> sessions = List.of(new FakeSession("alpha"));
    private final HttpClient client = HttpClient.newHttpClient();
    private HttpEndpoint endpoint;
    private String token;

    @BeforeEach
    void start() throws IOException {
        SessionRoutes routes = new SessionRoutes(new SessionDirectory() {
            @Override
            public Optional<Session> find(String name) {
                return sessions.stream().filter(session -> session.name().equals(name)).map(Session.class::cast).findFirst();
            }

            @Override
            public List<String> names() {
                return sessions.stream().map(FakeSession::name).toList();
            }
        }, sessions.getFirst().registered());
        Route fail = Route.post("explode", "always throws", InputSchema.object().build(), request -> {
            throw new IllegalStateException("internal detail");
        });
        endpoint = HttpEndpoint.start(0, folder, routes.routes(List.of(fail)));
        token = Files.readString(folder.resolve(HttpEndpoint.TOKEN_FILE)).strip();
    }

    @AfterEach
    void stop() {
        endpoint.stop();
    }

    private HttpResponse<byte[]> send(String method, String path, String body, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + endpoint.port() + path))
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (authorization != null) request.header("Authorization", authorization);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<byte[]> send(String method, String path, String body) throws Exception {
        return send(method, path, body, "Bearer " + token);
    }

    private static JsonObject json(HttpResponse<byte[]> response) {
        return JsonParser.parseString(new String(response.body())).getAsJsonObject();
    }

    @Test
    void thePortIsWrittenNextToTheTokenAndRemovedOnStop() throws Exception {
        assertEquals(endpoint.port() + "\n", Files.readString(folder.resolve(HttpEndpoint.PORT_FILE)));
        endpoint.stop();
        assertTrue(Files.notExists(folder.resolve(HttpEndpoint.PORT_FILE)));
        endpoint = HttpEndpoint.start(0, folder, List.of());
    }

    @Test
    void theIndexListsRoutesFromTheRegisteredTypesAndTheSessions() throws Exception {
        JsonObject index = json(send("GET", "/", null));
        List<String> routes = index.getAsJsonArray("routes").asList().stream()
            .map(route -> route.getAsJsonObject().get("method").getAsString() + " " + route.getAsJsonObject().get("path").getAsString()).toList();
        assertEquals(List.of("GET /", "GET /count", "GET /events", "POST /explode", "POST /nothing", "POST /say", "GET /snapshot"), routes);
        assertEquals("alpha", index.getAsJsonArray("sessions").get(0).getAsJsonObject().get("name").getAsString());
        JsonObject snapshot = index.getAsJsonArray("routes").asList().stream().map(route -> route.getAsJsonObject())
            .filter(route -> route.get("path").getAsString().equals("/snapshot")).findFirst().orElseThrow().getAsJsonObject("query");
        assertEquals(List.of("session", "x", "y", "width", "height"), List.copyOf(snapshot.getAsJsonObject("properties").keySet()));
    }

    @Test
    void aPostActionAnswersJsonAndTheOnlySessionMayBeLeftOut() throws Exception {
        HttpResponse<byte[]> response = send("POST", "/say", "{\"text\":\"hi\"}");
        assertEquals(200, response.statusCode());
        assertEquals("application/json", response.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("alpha says hi", JsonParser.parseString(new String(response.body())).getAsString());
        assertTrue(json(send("POST", "/nothing", "{\"session\":\"alpha\"}")).get("done").getAsBoolean());
    }

    @Test
    void aGetReadAnswersThePictureAsPngWithItsSize() throws Exception {
        HttpResponse<byte[]> response = send("GET", "/snapshot?x=1&y=2&width=3", null);
        assertEquals(200, response.statusCode());
        assertEquals("image/png", response.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("3x1", response.headers().firstValue("X-Image-Size").orElseThrow());
        assertEquals(0x89, response.body()[0] & 0xFF);
        assertEquals(7, JsonParser.parseString(new String(send("GET", "/count", null).body())).getAsInt());
    }

    @Test
    void eventsAreRecordedFromTheFirstRequestNamingTheSession() throws Exception {
        send("POST", "/say", "{\"text\":\"one\"}");
        send("POST", "/say", "{\"text\":\"two\"}");
        JsonObject events = json(send("GET", "/events?since=1&limit=5&types=Heard", null));
        assertEquals(1, events.getAsJsonArray("events").size());
        assertEquals("two", events.getAsJsonArray("events").get(0).getAsJsonObject().get("text").getAsString());
        assertEquals(2, events.get("next").getAsInt());
    }

    @Test
    void refusalsCarryTheirStatusAndAPlainMessage() throws Exception {
        assertEquals(401, send("GET", "/", null, null).statusCode());
        assertEquals(401, send("GET", "/", null, "Bearer wrong").statusCode());
        HttpRequest foreign = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + endpoint.port() + "/")).header("Authorization", "Bearer " + token).header("Origin", "https://example.com").build();
        assertEquals(403, client.send(foreign, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(404, send("GET", "/nope", null).statusCode());
        assertEquals(405, send("GET", "/say", null).statusCode());
        assertEquals(405, send("PUT", "/say", "{}").statusCode());
        assertEquals(404, send("POST", "/say", "{\"text\":\"a\",\"session\":\"beta\"}").statusCode());
    }

    @Test
    void badArgumentsAre400WithOneLineAndInternalFailuresAre500() throws Exception {
        HttpResponse<byte[]> missing = send("POST", "/say", "{}");
        assertEquals(400, missing.statusCode());
        assertEquals("text is required", json(missing).get("error").getAsString());
        assertEquals(400, send("POST", "/say", "[1]").statusCode());
        assertEquals(400, send("POST", "/say", "{nope").statusCode());
        assertEquals("unknown parameter depth", json(send("GET", "/snapshot?depth=1", null)).get("error").getAsString());
        assertEquals(400, send("GET", "/snapshot?x=1", null).statusCode());
        HttpResponse<byte[]> broken = send("POST", "/explode", "{}");
        assertEquals(500, broken.statusCode());
        assertEquals("/explode failed: java.lang.IllegalStateException: internal detail (stack trace in the game log)", json(broken).get("error").getAsString());
    }
}
