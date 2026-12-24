package lt.tsx.hlr.companion.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelViewOptions;
import lt.tsx.hlr.api.RenderedFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompanionSocketTest {
    private static final String POSE = "x=1&y=2&z=3&yaw=4&pitch=5";

    private final FakeLevels fake = new FakeLevels();

    @TempDir
    Path folder;
    private CompanionEndpoint endpoint;
    private UnixDomainSocketAddress address;

    @BeforeEach
    void start() throws IOException {
        endpoint = CompanionEndpoint.start(folder, CompanionSettings.DEFAULT, fake.levels);
        address = UnixDomainSocketAddress.of(folder.resolve(CompanionEndpoint.SOCKET_FILE));
    }

    @AfterEach
    void stop() {
        endpoint.stop();
    }

    private RawHttp get(String path) throws IOException {
        return RawHttp.send(address, RawHttp.get(path));
    }

    private void assertError(int status, String message, String path) throws IOException {
        RawHttp response = get(path);
        assertEquals(message, JsonParser.parseString(response.text()).getAsJsonObject().get("error").getAsString(), path);
        assertEquals(status, response.status(), path);
    }

    @Test
    void theSocketFileIsOwnerOnlyAndGoneAfterStop() throws Exception {
        Path file = folder.resolve(CompanionEndpoint.SOCKET_FILE);
        assertEquals(Optional.of(file), endpoint.socketFile());
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertTrue(endpoint.port().isEmpty());
        endpoint.stop();
        assertTrue(Files.notExists(file));
        endpoint = CompanionEndpoint.start(folder, CompanionSettings.DEFAULT, fake.levels);
    }

    @Test
    void aStaleSocketFileIsReplacedAndALiveOneIsNot() throws Exception {
        endpoint.stop();
        Path file = folder.resolve(CompanionEndpoint.SOCKET_FILE);
        Files.writeString(file, "left behind");
        endpoint = CompanionEndpoint.start(folder, CompanionSettings.DEFAULT, fake.levels);
        assertEquals(200, get("/").status());
        assertThrows(IOException.class, () -> CompanionEndpoint.start(folder, CompanionSettings.DEFAULT, fake.levels));
        assertEquals(200, get("/").status());
    }

    @Test
    void noTokenIsAskedOnTheSocket() throws Exception {
        assertEquals(200, get("/").status());
        assertTrue(Files.notExists(folder.resolve(CompanionEndpoint.TOKEN_FILE)));
        assertTrue(Files.notExists(folder.resolve(CompanionEndpoint.PORT_FILE)));
    }

    @Test
    void aCallerThatGoesAwayMidPictureLeavesTheNextPictureWorking() throws Exception {
        fake.names.add("slow");
        try (SocketChannel caller = SocketChannel.open(address)) {
            caller.write(ByteBuffer.wrap(RawHttp.get("/picture?session=slow&" + POSE).getBytes(StandardCharsets.ISO_8859_1)));
            assertTrue(fake.slowPictureStarted.await(5, TimeUnit.SECONDS));
        }
        assertEquals(200, get("/picture?session=alpha&" + POSE).status());
        fake.slowFrame.complete(new RenderedFrame(new Image(1, 1, new byte[4])));
        assertEquals(2, fake.closedViews);
        assertEquals(200, get("/picture?session=alpha&" + POSE).status());
    }

    @Test
    void theIndexListsWhatCanBePictured() throws Exception {
        RawHttp response = get("/");
        assertEquals("{\"sessions\":[{\"name\":\"alpha\"}]}", response.text());
        assertEquals("application/json", response.header("Content-Type"));
        assertEquals("close", response.header("Connection"));
    }

    @Test
    void aPictureIsAnsweredAsPngWithItsSize() throws Exception {
        RawHttp response = get("/picture?width=3&height=1");
        assertEquals(200, response.status());
        assertEquals("image/png", response.header("Content-Type"));
        assertEquals("3x1", response.header("X-Image-Size"));
        assertEquals(String.valueOf(response.body().length), response.header("Content-Length"));
        assertEquals(0x89, response.body()[0] & 0xFF);
    }

    @Test
    void parametersLeftOutTakeTheirDefaults() throws Exception {
        get("/picture?session=alpha");
        assertEquals(new FakeLevels.Taken(Optional.of(FakeLevels.EYES), 854, 480, LevelViewOptions.DEFAULT), fake.taken.getFirst());
        assertEquals(1, fake.closedViews);
    }

    @Test
    void everyParameterReachesThePicture() throws Exception {
        get("/picture?" + POSE + "&width=1e1&height=3.0&brightness=0.5&fieldOfView=90&distanceInChunks=10&smoothLighting=false");
        assertEquals(
            new FakeLevels.Taken(Optional.of(new CameraPose(1, 2, 3, 4, 5)), 10, 3, new LevelViewOptions(0.5F, 90.0F, 10, false)),
            fake.taken.getFirst()
        );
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
        assertTrue(fake.taken.isEmpty());
    }

    @Test
    void theSessionIsResolvedBeforeTheParameters() throws Exception {
        assertError(404, "no session named beta; sessions: [alpha]", "/picture?session=beta&width=abc");
        fake.names.add("broken");
        assertError(400, "session is required; sessions: [alpha, broken]", "/picture?width=abc");
        fake.names.clear();
        assertError(404, "there is no session yet", "/picture");
    }

    @Test
    void aLevelWithoutAPlayerNeedsAPose() throws Exception {
        fake.names.set(0, "empty");
        assertError(400, "empty has no player, so a Picture needs a camera", "/picture");
        assertEquals(200, get("/picture?" + POSE).status());
    }

    @Test
    void aFailedPictureIs500() throws Exception {
        fake.names.add("broken");
        assertError(500, "/picture failed: java.lang.IllegalStateException: internal detail (stack trace in the game log)", "/picture?session=broken");
    }

    @Test
    void otherPathsAndMethodsAreRefused() throws Exception {
        assertError(404, "no route /nope; routes are / and /picture", "/nope");
        RawHttp posted = RawHttp.send(address, "POST /picture HTTP/1.1\r\nHost: x\r\n\r\n");
        assertEquals(405, posted.status());
        assertEquals("GET", posted.header("Allow"));
    }

    @Test
    void malformedRequestsAre400() throws Exception {
        assertEquals(400, RawHttp.send(address, "nonsense\r\n\r\n").status());
        assertEquals(400, RawHttp.send(address, "GET http://x/ HTTP/1.1\r\n\r\n").status());
        assertEquals(400, RawHttp.send(address, "GET / HTTP/1.1\r\nContent-Length: 4\r\n\r\nbody").status());
        assertEquals(431, RawHttp.send(address, "GET / HTTP/1.1\r\nX: " + "a".repeat(20000) + "\r\n\r\n").status());
    }
}
