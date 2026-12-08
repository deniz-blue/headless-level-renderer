package lt.tsx.headlessmc.session;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Registry;

public final class HandlerRegistry implements Registry {
    private record Entry<H>(Class<?> requiredUnwrap, H handler) {
        boolean supports(Set<Class<?>> unwrapTypes) {
            return unwrapTypes.stream().anyMatch(requiredUnwrap::isAssignableFrom);
        }
    }

    private final Map<Class<?>, List<Entry<ReadHandler<?, ?>>>> keys = new ConcurrentHashMap<>();

    @Override
    public <K extends Key<V>, V> void onRead(Class<K> key, Class<?> requiredUnwrap, ReadHandler<K, V> handler) {
        add(keys, key, new Entry<>(requiredUnwrap, handler));
    }

    @SuppressWarnings("unchecked")
    <K extends Key<V>, V> Optional<ReadHandler<K, V>> readHandler(Class<?> key, Set<Class<?>> unwrapTypes) {
        return find(keys, key, unwrapTypes).map(handler -> (ReadHandler<K, V>) handler);
    }

    public Registered registeredFor(Set<Class<?>> unwrapTypes) {
        return new Registered(supported(keys, unwrapTypes).stream().map(HandlerRegistry::<Key<?>>typed).collect(Collectors.toSet()));
    }

    public Registered all() {
        return new Registered(keys.keySet().stream().map(HandlerRegistry::<Key<?>>typed).collect(Collectors.toSet()));
    }

    @SuppressWarnings("unchecked")
    private static <T> Class<? extends T> typed(Class<?> type) {
        return (Class<? extends T>) type;
    }

    private static <H> void add(Map<Class<?>, List<Entry<H>>> table, Class<?> type, Entry<H> entry) {
        table.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<>()).add(entry);
    }

    private static <H> Optional<H> find(Map<Class<?>, List<Entry<H>>> table, Class<?> type, Set<Class<?>> unwrapTypes) {
        return table.getOrDefault(type, List.of()).stream().filter(entry -> entry.supports(unwrapTypes)).map(Entry::handler).findFirst();
    }

    private static <H> Set<Class<?>> supported(Map<Class<?>, List<Entry<H>>> table, Set<Class<?>> unwrapTypes) {
        return table.entrySet().stream()
            .filter(entry -> entry.getValue().stream().anyMatch(handler -> handler.supports(unwrapTypes)))
            .map(Map.Entry::getKey)
            .collect(Collectors.toSet());
    }
}
