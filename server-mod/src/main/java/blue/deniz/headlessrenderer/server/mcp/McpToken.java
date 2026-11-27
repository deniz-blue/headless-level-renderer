package blue.deniz.headlessrenderer.server.mcp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

final class McpToken {
    private static final int RANDOM_BYTES = 32;

    private final byte[] value;

    private McpToken(String value) {
        this.value = value.getBytes(StandardCharsets.UTF_8);
    }

    static McpToken readOrCreate(Path file) throws IOException {
        if (!Files.exists(file)) {
            byte[] random = new byte[RANDOM_BYTES];
            new SecureRandom().nextBytes(random);
            Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(file, HexFormat.of().formatHex(random));
        }
        return new McpToken(Files.readString(file).strip());
    }

    boolean matchesAuthorizationHeader(String header) {
        if (header == null || !header.startsWith("Bearer ")) return false;
        return MessageDigest.isEqual(value, header.substring("Bearer ".length()).strip().getBytes(StandardCharsets.UTF_8));
    }
}
