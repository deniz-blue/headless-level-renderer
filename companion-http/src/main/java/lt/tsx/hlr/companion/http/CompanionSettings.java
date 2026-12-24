package lt.tsx.hlr.companion.http;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record CompanionSettings(boolean socketEnabled, boolean portEnabled, int portNumber, boolean warmUpEnabled) {
    public static final String FILE_NAME = "hlr-companion.properties";
    public static final CompanionSettings DEFAULT = new CompanionSettings(true, false, 0, false);
    private static final String DEFAULT_FILE = """
        # The socket file hlr-companion.sock in the game folder. Owner-only where the system has permissions.
        socket.enabled=true
        # A port on 127.0.0.1. Requests need the token in hlr-companion-token in the game folder,
        # and the port in use is written to hlr-companion-port.
        port.enabled=false
        # 0 picks a free port at each start.
        port.number=0
        # A dedicated server draws one picture of its spawn when it starts, so the first one asked for is quicker.
        # Off, the renderer takes no memory until a picture is asked for.
        warmUp.enabled=false
        """;

    public CompanionSettings {
        if (portNumber < 0 || portNumber > 65535) throw new IllegalArgumentException("port.number must be within 0..65535");
    }

    public static CompanionSettings readOrCreate(Path file) throws IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, DEFAULT_FILE);
            return DEFAULT;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        }
        return new CompanionSettings(
            flag(file, properties, "socket.enabled", DEFAULT.socketEnabled()),
            flag(file, properties, "port.enabled", DEFAULT.portEnabled()),
            number(file, properties, "port.number", DEFAULT.portNumber()),
            flag(file, properties, "warmUp.enabled", DEFAULT.warmUpEnabled())
        );
    }

    private static boolean flag(Path file, Properties properties, String key, boolean fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        if (!value.strip().equals("true") && !value.strip().equals("false")) throw new IllegalArgumentException(file + ": " + key + " must be true or false");
        return Boolean.parseBoolean(value.strip());
    }

    private static int number(Path file, Properties properties, String key, int fallback) {
        String value = properties.getProperty(key);
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(file + ": " + key + " must be a whole number");
        }
    }
}
