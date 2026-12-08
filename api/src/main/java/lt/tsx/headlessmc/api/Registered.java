package lt.tsx.headlessmc.api;

import java.util.Set;

public record Registered(Set<Class<? extends Key<?>>> keys, Set<Class<? extends Event>> events) {
    public Registered {
        keys = Set.copyOf(keys);
        events = Set.copyOf(events);
    }
}
