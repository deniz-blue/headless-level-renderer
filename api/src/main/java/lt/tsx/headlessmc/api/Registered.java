package lt.tsx.headlessmc.api;

import java.util.Set;

public record Registered(Set<Class<? extends Key<?>>> keys) {
    public Registered {
        keys = Set.copyOf(keys);
    }
}
