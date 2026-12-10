package lt.tsx.hlr.companion.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompanionSettingsTest {
    @TempDir
    Path folder;

    @Test
    void aMissingFileIsWrittenWithTheDefaults() throws Exception {
        Path file = folder.resolve("config").resolve(CompanionSettings.FILE_NAME);
        assertEquals(CompanionSettings.DEFAULT, CompanionSettings.readOrCreate(file));
        assertEquals(CompanionSettings.DEFAULT, CompanionSettings.readOrCreate(file));
    }

    @Test
    void valuesAreRead() throws Exception {
        Path file = folder.resolve("settings.properties");
        Files.writeString(file, "socket.enabled=false\nport.enabled=true\nport.number=25613\nwarmUp.enabled=false\n");
        assertEquals(new CompanionSettings(false, true, 25613, false), CompanionSettings.readOrCreate(file));
    }

    @Test
    void badValuesNameTheFile() throws Exception {
        Path file = folder.resolve("settings.properties");
        Files.writeString(file, "port.enabled=yes\n");
        assertThrows(IllegalArgumentException.class, () -> CompanionSettings.readOrCreate(file));
        Files.writeString(file, "port.number=70000\n");
        assertThrows(IllegalArgumentException.class, () -> CompanionSettings.readOrCreate(file));
    }
}
