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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.Image;
import lt.tsx.headlessmc.render.LevelViewOptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HttpEndpointTest {
    private static final String POSE = "x=1&y=2&z=3&yaw=4&pitch=5";

    private final List<String> names = new ArrayList<>(List.of("alpha"));
    private final List<PictureRequest> taken = new ArrayList<>();
    private final HttpClient client = HttpClient.newHttpClient();

    @TempDir
    Path folder;
    private HttpEndpoint endpoint;
    private String token;

    private final PictureSources sources = new PictureSources() {
        @Override
        public List<String> names() {
            return names;
        }

        @Override
        public Optional<PictureSource> find(String name) {
            if (!names.contains(name)) return Optional.empty();
            return Optional.of(request -> {
                if (name.equals("broken")) return CompletableFuture.failedFuture(new IllegalStateException("internal detail"));
                taken.add(request);
                return CompletableFuture.completedFuture(new Image(request.width(), request.height(), new byte[request.width() * request.height() * 4]));
            });
        }
    };

    @BeforeEach
    void start() throws IOException {
        endpoint = HttpEndpoint.start(0, folder, sources);
        token = Files.readString(folder.resolve(HttpEndpoint.TOKEN_FILE)).strip();
    }

    @AfterEach
    void stop() {
        endpoint.stop();
    }

    private HttpResponse<byte[]> send(String method, String path, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + endpoint.port() + path))
            .method(method, HttpRequest.BodyPublishers.noBody());
        if (authorization != null) request.header("Authorization", authorization);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<byte[]> get(String path) throws Exception {
        return send("GET", path, "Bearer " + token);
    }

    private static JsonObject json(HttpResponse<byte[]> response) {
        return JsonParser.parseString(new String(response.body())).getAsJsonObject();
    }

    private void assertError(int status, String message, String path) throws Exception {
        HttpResponse<byte[]> response = get(path);
        assertEquals(message, json(response).get("error").getAsString(), path);
        assertEquals(status, response.statusCode(), path);
    }

    @Test
    void thePortIsWrittenNextToTheTokenAndRemovedOnStop() throws Exception {
        assertEquals(endpoint.port() + "\n", Files.readString(folder.resolve(HttpEndpoint.PORT_FILE)));
        endpoint.stop();
        assertTrue(Files.notExists(folder.resolve(HttpEndpoint.PORT_FILE)));
        endpoint = HttpEndpoint.start(0, folder, sources);
    }

    @Test
    void theIndexListsWhatCanBePictured() throws Exception {
        assertEquals("{\"sessions\":[{\"name\":\"alpha\"}]}", new String(get("/").body()));
    }

    @Test
    void aPictureIsAnsweredAsPngWithItsSize() throws Exception {
        HttpResponse<byte[]> response = get("/picture?width=3&height=1");
        assertEquals(200, response.statusCode());
        assertEquals("image/png", response.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("3x1", response.headers().firstValue("X-Image-Size").orElseThrow());
        assertEquals(0x89, response.body()[0] & 0xFF);
    }

    @Test
    void parametersLeftOutTakeTheirDefaults() throws Exception {
        get("/picture?session=alpha");
        assertEquals(new PictureRequest(Optional.empty(), 854, 480, LevelViewOptions.DEFAULT), taken.getFirst());
    }

    @Test
    void everyParameterReachesThePicture() throws Exception {
        get("/picture?" + POSE + "&width=1e1&height=3.0&brightness=0.5&fieldOfView=90&distanceInChunks=10&smoothLighting=false");
        assertEquals(new PictureRequest(Optional.of(new CameraPose(1, 2, 3, 4, 5)), 10, 3, new LevelViewOptions(0.5F, 90.0F, 10, false)), taken.getFirst());
    }

    @Test
    void badParametersAre400WithOneLine() throws Exception {
        assertError(400, "y is required", "/picture?x=1&width=3.5");
        assertError(400, "x must be a number", "/picture?x=&y=2&z=3&yaw=4&pitch=5");
        assertError(400, "Camera: camera values must be finite", "/picture?x=1e999&y=2&z=3&yaw=4&pitch=5");
        assertError(400, "Camera: pitch must be within -90..90", "/picture?x=1&y=2&z=3&yaw=4&pitch=100&width=0");
        assertError(400, "width must be a number", "/picture?depth=1&width=abc");
        assertError(400, "smoothLighting must be true or false", "/picture?smoothLighting");
        assertError(400, "unknown parameter depth", "/picture?depth=1");
        assertError(400, "3.5 is not a whole number", "/picture?brightness=2&height=3.5");
        assertError(400, "cannot read 99999999999 as int", "/picture?width=99999999999");
        assertError(400, "LevelViewOptions: brightness must be within 0..1", "/picture?brightness=2&width=0");
        assertError(400, "LevelViewOptions: distanceInChunks must be within 2..32", "/picture?distanceInChunks=33");
        assertError(400, "Picture: picture size must be within 1..4096", "/picture?height=4097");
        assertError(400, "parameter session is given twice", "/picture?session=alpha&session=alpha");
        assertTrue(taken.isEmpty());
    }

    @Test
    void theSessionIsResolvedBeforeTheParameters() throws Exception {
        assertError(404, "no session named beta; sessions: [alpha]", "/picture?session=beta&width=abc");
        names.add("broken");
        assertError(400, "session is required; sessions: [alpha, broken]", "/picture?width=abc");
        names.clear();
        assertError(404, "there is no session yet", "/picture");
    }

    @Test
    void aFailedPictureIs500() throws Exception {
        names.add("broken");
        assertError(500, "/picture failed: java.lang.IllegalStateException: internal detail (stack trace in the game log)", "/picture?session=broken");
    }

    @Test
    void refusalsCarryTheirStatus() throws Exception {
        assertEquals(401, send("GET", "/", null).statusCode());
        assertEquals(401, send("GET", "/", "Bearer wrong").statusCode());
        HttpRequest foreign = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + endpoint.port() + "/"))
            .header("Authorization", "Bearer " + token).header("Origin", "https://example.com").build();
        assertEquals(403, client.send(foreign, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertError(404, "no route /nope; routes are / and /picture", "/nope");
        HttpResponse<byte[]> posted = send("POST", "/picture", "Bearer " + token);
        assertEquals(405, posted.statusCode());
        assertEquals("GET", posted.headers().firstValue("Allow").orElseThrow());
    }
}
