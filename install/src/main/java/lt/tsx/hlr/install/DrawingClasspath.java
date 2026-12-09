package lt.tsx.hlr.install;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class DrawingClasspath {
    private static final List<String> LIBRARIES = List.of("/libraries/org/lwjgl/", "/libraries/com/ibm/icu/");
    private static final List<String> LIBRARIES_NOT_USED = List.of("/lwjgl-openal/", "/lwjgl-tinyfd/", "/lwjgl-jemalloc/");

    public record Fetched(List<Path> classpath, long downloadedBytes) {
        public Fetched {
            classpath = List.copyOf(classpath);
        }
    }

    private DrawingClasspath() {
    }

    public static Fetched fetchClientJarAndLibraries(Installer installer, String minecraftVersion) throws IOException {
        return fetch(installer, minecraftVersion, true);
    }

    public static Fetched fetchLibraries(Installer installer, String minecraftVersion) throws IOException {
        return fetch(installer, minecraftVersion, false);
    }

    private static Fetched fetch(Installer installer, String minecraftVersion, boolean withClientJar) throws IOException {
        InstallPlan plan = installer.planClientRuntime(minecraftVersion).onlyFiles(file -> {
            String path = file.path().toString().replace('\\', '/');
            boolean isClientJar = path.endsWith("/versions/" + minecraftVersion + "/" + minecraftVersion + ".jar");
            if (isClientJar) return withClientJar;
            return LIBRARIES.stream().anyMatch(path::contains) && LIBRARIES_NOT_USED.stream().noneMatch(path::contains);
        });
        long missingBytes = plan.files().stream().filter(file -> !Files.isRegularFile(file.path())).mapToLong(RemoteFile::size).sum();
        installer.download(plan.files());
        return new Fetched(plan.installation().classpath(), missingBytes);
    }
}
