package lt.tsx.headlessmc.api;

import java.util.Set;

public record Registered(Set<Class<? extends Action<?>>> actions, Set<Class<? extends Key<?>>> keys, Set<Class<? extends Event>> events) {
    public Registered {
        actions = Set.copyOf(actions);
        keys = Set.copyOf(keys);
        events = Set.copyOf(events);
    }
}
