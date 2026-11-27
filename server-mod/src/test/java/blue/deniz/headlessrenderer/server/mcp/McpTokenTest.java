package blue.deniz.headlessrenderer.server.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class McpTokenTest {
    @TempDir
    Path folder;

    @Test
    void createsAPrivateFileOnceAndKeepsIt() throws Exception {
        Path file = folder.resolve("mcp-token");
        McpToken.readOrCreate(file);
        String first = Files.readString(file);
        McpToken.readOrCreate(file);
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertEquals(first, Files.readString(file));
        assertEquals(64, first.length());
    }

    @Test
    void acceptsOnlyTheBearerHeaderWithTheToken() throws Exception {
        Path file = folder.resolve("mcp-token");
        Files.writeString(file, "secret\n");
        McpToken token = McpToken.readOrCreate(file);
        assertTrue(token.matchesAuthorizationHeader("Bearer secret"));
        assertFalse(token.matchesAuthorizationHeader("Bearer secre"));
        assertFalse(token.matchesAuthorizationHeader("secret"));
        assertFalse(token.matchesAuthorizationHeader(null));
    }
}
