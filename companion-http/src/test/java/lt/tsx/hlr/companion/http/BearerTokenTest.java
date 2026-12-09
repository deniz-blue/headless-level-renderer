package lt.tsx.hlr.companion.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BearerTokenTest {
    @TempDir
    Path folder;

    @Test
    void createsAPrivateFileOnceAndKeepsIt() throws Exception {
        Path file = folder.resolve("hlr-companion-token");
        BearerToken.readOrCreate(file);
        String first = Files.readString(file);
        BearerToken.readOrCreate(file);
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertEquals(first, Files.readString(file));
        assertEquals(64, first.length());
    }

    @Test
    void acceptsOnlyTheBearerHeaderWithTheToken() throws Exception {
        Path file = folder.resolve("hlr-companion-token");
        Files.writeString(file, "secret\n");
        BearerToken token = BearerToken.readOrCreate(file);
        assertTrue(token.matchesAuthorizationHeader("Bearer secret"));
        assertFalse(token.matchesAuthorizationHeader("Bearer secre"));
        assertFalse(token.matchesAuthorizationHeader("secret"));
        assertFalse(token.matchesAuthorizationHeader(null));
    }
}
