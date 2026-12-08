package lt.tsx.headlessmc.api;

import java.util.List;
import java.util.Optional;

public interface ViewableLevels {
    List<String> ids();

    Optional<ViewableLevel> find(String id);
}
