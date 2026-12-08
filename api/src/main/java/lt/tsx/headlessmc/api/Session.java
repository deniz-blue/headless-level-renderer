package lt.tsx.headlessmc.api;

import java.util.Optional;

public interface Session {
    String name();

    <V> V read(Key<V> key);

    <T> Optional<T> unwrap(Class<T> type);

    Registered registered();
}
