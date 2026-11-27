package lt.tsx.headlessmc.install;

import java.util.List;

public record InstallPlan(Installation installation, List<RemoteFile> files) {
    public InstallPlan {
        files = List.copyOf(files);
    }
}
