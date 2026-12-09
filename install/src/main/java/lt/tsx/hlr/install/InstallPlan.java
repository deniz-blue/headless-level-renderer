package lt.tsx.hlr.install;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

public record InstallPlan(Installation installation, List<RemoteFile> files) {
    public InstallPlan {
        files = List.copyOf(files);
    }

    public InstallPlan onlyFiles(Predicate<RemoteFile> wanted) {
        List<RemoteFile> kept = files.stream().filter(wanted).toList();
        List<Path> keptPaths = kept.stream().map(RemoteFile::path).toList();
        Installation narrowed = new Installation(installation.version(), installation.classpath().stream().filter(keptPaths::contains).toList(),
            installation.mainClass(), installation.assetsFolder(), installation.assetIndex());
        return new InstallPlan(narrowed, kept);
    }
}
