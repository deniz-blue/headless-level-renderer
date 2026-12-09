package lt.tsx.hlr.install;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordedManifestTest {
    private static final URI FIXTURE = URI.create("https://fixture.test/");

    @TempDir
    Path root;

    private final AtomicInteger fetches = new AtomicInteger();

    private byte[] fetchRecorded(URI uri) throws IOException {
        fetches.incrementAndGet();
        String path = FIXTURE.relativize(uri).getPath();
        try (InputStream in = RecordedManifestTest.class.getResourceAsStream("/recorded/" + path)) {
            if (in == null) throw new IOException("not recorded: " + uri);
            return in.readAllBytes();
        }
    }

    private Installer installer(OperatingSystem system) {
        return installer(system, this::fetchRecorded);
    }

    private Installer installer(OperatingSystem system, Downloads downloads) {
        return new Installer(root, downloads, system, FIXTURE.resolve("version_manifest_v2.json"), FIXTURE.resolve("resources/"));
    }

    private List<String> classpathNames(Installation installation) {
        return installation.classpath().stream().map(path -> path.getFileName().toString()).toList();
    }

    @Test
    void linuxPlanKeepsLinuxLibrariesThenTheClientJar() throws IOException {
        Installation installation = installer(OperatingSystem.LINUX).plan("1.21.1").installation();
        assertEquals(List.of("plain-1.0.jar", "lwjgl-3.3.3-natives-linux.jar", "not-on-mac-1.0.jar", "1.21.1.jar"), classpathNames(installation));
        assertEquals("net.minecraft.client.main.Main", installation.mainClass());
        assertEquals(root.resolve("assets"), installation.assetsFolder());
        assertEquals("17", installation.assetIndex());
    }

    @Test
    void macPlanSwapsNativesAndDropsDisallowedLibrary() throws IOException {
        Installation installation = installer(OperatingSystem.OSX).plan("1.21.1").installation();
        assertEquals(List.of("plain-1.0.jar", "lwjgl-3.3.3-natives-macos.jar", "1.21.1.jar"), classpathNames(installation));
    }

    @Test
    void planIncludesAssetObjectsByHash() throws IOException {
        InstallPlan plan = installer(OperatingSystem.LINUX).plan("1.21.1");
        List<Path> objects = plan.files().stream().map(RemoteFile::path).filter(path -> path.startsWith(root.resolve("assets/objects"))).toList();
        assertEquals(2, objects.size());
        assertTrue(objects.contains(root.resolve("assets/objects/17/1728e8f7005d77be97c1226a5d1a90f471c1085d")));
        assertTrue(Files.isRegularFile(root.resolve("assets/indexes/17.json")));
        assertTrue(Files.isRegularFile(root.resolve("versions/1.21.1/1.21.1.json")));
    }

    @Test
    void installWritesEveryFileWithItsRecordedBytes() throws IOException {
        Installation installation = installer(OperatingSystem.LINUX).install("1.21.1");
        for (Path jar : installation.classpath()) assertTrue(Files.isRegularFile(jar), jar + " is missing");
        assertArrayEquals("client jar bytes".getBytes(), Files.readAllBytes(root.resolve("versions/1.21.1/1.21.1.jar")));
    }

    @Test
    void secondInstallFetchesOnlyTheManifest() throws IOException {
        installer(OperatingSystem.LINUX).install("1.21.1");
        fetches.set(0);
        installer(OperatingSystem.LINUX).install("1.21.1");
        assertEquals(1, fetches.get());
    }

    @Test
    void wrongHashFailsAndLeavesNoFile() {
        Installer tampered = installer(OperatingSystem.LINUX, uri -> {
            byte[] bytes = fetchRecorded(uri);
            return uri.getPath().endsWith("client.jar") ? "tampered".getBytes() : bytes;
        });
        IOException failure = assertThrows(IOException.class, () -> tampered.install("1.21.1"));
        assertTrue(failure.getMessage().contains("client.jar"), failure.getMessage());
        assertFalse(Files.exists(root.resolve("versions/1.21.1/1.21.1.jar")));
    }

    @Test
    void unknownVersionIsRefused() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> installer(OperatingSystem.LINUX).plan("0.0.1"));
        assertTrue(failure.getMessage().contains("0.0.1"));
    }

    @Test
    void clientRuntimePlanHasNoAssetObjects() throws IOException {
        InstallPlan plan = installer(OperatingSystem.LINUX).planClientRuntime("1.21.1");
        assertEquals(List.of("plain-1.0.jar", "lwjgl-3.3.3-natives-linux.jar", "not-on-mac-1.0.jar", "1.21.1.jar"),
            plan.files().stream().map(file -> file.path().getFileName().toString()).toList());
    }

    @Test
    void drawingClasspathHasOnlyLwjglAndTheClientJar() throws IOException {
        DrawingClasspath.Fetched fetched = DrawingClasspath.fetchClientJarAndLibraries(installer(OperatingSystem.LINUX), "1.21.1");
        assertEquals(List.of("lwjgl-3.3.3-natives-linux.jar", "1.21.1.jar"), classpathNames(new Installation("1.21.1", fetched.classpath(), "", root, "")));
        assertTrue(fetched.downloadedBytes() > 0);
    }

    @Test
    void drawingLibrariesLeaveOutTheClientJar() throws IOException {
        DrawingClasspath.Fetched fetched = DrawingClasspath.fetchLibraries(installer(OperatingSystem.LINUX), "1.21.1");
        assertEquals(List.of("lwjgl-3.3.3-natives-linux.jar"), fetched.classpath().stream().map(path -> path.getFileName().toString()).toList());
    }

    @Test
    void drawingClasspathSecondStartNeedsNoNetwork() throws IOException {
        DrawingClasspath.Fetched first = DrawingClasspath.fetchClientJarAndLibraries(installer(OperatingSystem.LINUX), "1.21.1");
        Installer offline = installer(OperatingSystem.LINUX, uri -> {
            throw new IOException("offline");
        });
        DrawingClasspath.Fetched second = DrawingClasspath.fetchClientJarAndLibraries(offline, "1.21.1");
        assertEquals(first.classpath(), second.classpath());
        assertEquals(0, second.downloadedBytes());
    }
}
