package lt.tsx.hlr.companion.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompanionPortTest {
    private final FakeLevels fake = new FakeLevels();

    @TempDir
    Path folder;
    private CompanionEndpoint endpoint;
    private InetSocketAddress address;
    private String token;

    @BeforeEach
    void start() throws IOException {
        endpoint = CompanionEndpoint.start(folder, new CompanionSettings(false, true, 0, false), fake.levels);
        address = new InetSocketAddress(InetAddress.getLoopbackAddress(), endpoint.port().orElseThrow());
        token = Files.readString(folder.resolve(CompanionEndpoint.TOKEN_FILE)).strip();
    }

    @AfterEach
    void stop() {
        endpoint.stop();
    }

    @Test
    void thePortIsWrittenNextToTheTokenAndRemovedOnStop() throws Exception {
        assertEquals(endpoint.port().orElseThrow() + "\n", Files.readString(folder.resolve(CompanionEndpoint.PORT_FILE)));
        assertTrue(endpoint.socketFile().isEmpty());
        assertTrue(Files.notExists(folder.resolve(CompanionEndpoint.SOCKET_FILE)));
        endpoint.stop();
        assertTrue(Files.notExists(folder.resolve(CompanionEndpoint.PORT_FILE)));
        endpoint = CompanionEndpoint.start(folder, new CompanionSettings(false, true, 0, false), fake.levels);
    }

    @Test
    void aRequestWithTheTokenIsAnswered() throws Exception {
        RawHttp index = RawHttp.send(address, RawHttp.get("/", "Authorization: Bearer " + token));
        assertEquals(200, index.status());
        assertEquals("{\"sessions\":[{\"name\":\"alpha\"}]}", index.text());
        RawHttp picture = RawHttp.send(address, RawHttp.get("/picture?width=3&height=1", "Authorization: Bearer " + token));
        assertEquals("3x1", picture.header("X-Image-Size"));
    }

    @Test
    void refusalsCarryTheirStatus() throws Exception {
        assertEquals(401, RawHttp.send(address, RawHttp.get("/")).status());
        assertEquals(401, RawHttp.send(address, RawHttp.get("/", "Authorization: Bearer wrong")).status());
        assertEquals(403, RawHttp.send(address, RawHttp.get("/", "Authorization: Bearer " + token, "Origin: https://example.com")).status());
        assertEquals(200, RawHttp.send(address, RawHttp.get("/", "Authorization: Bearer " + token, "Origin: http://localhost:3000")).status());
    }

    @Test
    void bothTransportsServeTheSameLevels() throws Exception {
        endpoint.stop();
        endpoint = CompanionEndpoint.start(folder, new CompanionSettings(true, true, 0, false), fake.levels);
        RawHttp overSocket = RawHttp.send(java.net.UnixDomainSocketAddress.of(folder.resolve(CompanionEndpoint.SOCKET_FILE)), RawHttp.get("/"));
        RawHttp overPort = RawHttp.send(
            new InetSocketAddress(InetAddress.getLoopbackAddress(), endpoint.port().orElseThrow()), RawHttp.get("/", "Authorization: Bearer " + token)
        );
        assertEquals(overSocket.text(), overPort.text());
    }
}
