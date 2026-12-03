package lt.tsx.headlessmc.http;

import java.util.List;
import java.util.Optional;
import lt.tsx.headlessmc.api.Session;

public interface SessionDirectory {
    Optional<Session> find(String name);

    List<String> names();
}
