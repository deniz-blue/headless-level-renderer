package lt.tsx.headlessmc.install;

import java.nio.file.Path;
import java.util.List;

public record Installation(String version, List<Path> classpath, String mainClass, Path assetsFolder, String assetIndex) {
    public Installation {
        classpath = List.copyOf(classpath);
    }
}
