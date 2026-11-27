package lt.tsx.headlessmc.session;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Registry;

public final class HandlerRegistry implements Registry {
    private record Entry<H>(Class<?> requiredUnwrap, H handler) {
        boolean supports(Set<Class<?>> unwrapTypes) {
            return unwrapTypes.stream().anyMatch(requiredUnwrap::isAssignableFrom);
        }
    }

    private final Map<Class<?>, List<Entry<ActionHandler<?, ?>>>> actions = new ConcurrentHashMap<>();
    private final Map<Class<?>, List<Entry<ReadHandler<?, ?>>>> keys = new ConcurrentHashMap<>();
    private final Map<Class<?>, List<Entry<EventSource<?>>>> events = new ConcurrentHashMap<>();

    @Override
    public <A extends Action<R>, R> void onAction(Class<A> action, Class<?> requiredUnwrap, ActionHandler<A, R> handler) {
        add(actions, action, new Entry<>(requiredUnwrap, handler));
    }

    @Override
    public <K extends Key<V>, V> void onRead(Class<K> key, Class<?> requiredUnwrap, ReadHandler<K, V> handler) {
        add(keys, key, new Entry<>(requiredUnwrap, handler));
    }

    @Override
    public <E extends Event> void publishes(Class<E> event, Class<?> requiredUnwrap, EventSource<E> source) {
        add(events, event, new Entry<>(requiredUnwrap, source));
    }

    @SuppressWarnings("unchecked")
    <A extends Action<R>, R> Optional<ActionHandler<A, R>> actionHandler(Class<?> action, Set<Class<?>> unwrapTypes) {
        return find(actions, action, unwrapTypes).map(handler -> (ActionHandler<A, R>) handler);
    }

    @SuppressWarnings("unchecked")
    <K extends Key<V>, V> Optional<ReadHandler<K, V>> readHandler(Class<?> key, Set<Class<?>> unwrapTypes) {
        return find(keys, key, unwrapTypes).map(handler -> (ReadHandler<K, V>) handler);
    }

    @SuppressWarnings("unchecked")
    <E extends Event> Optional<EventSource<E>> eventSource(Class<E> event, Set<Class<?>> unwrapTypes) {
        return find(events, event, unwrapTypes).map(source -> (EventSource<E>) source);
    }

    public Registered registeredFor(Set<Class<?>> unwrapTypes) {
        return new Registered(
            supported(actions, unwrapTypes).stream().map(HandlerRegistry::<Action<?>>typed).collect(Collectors.toSet()),
            supported(keys, unwrapTypes).stream().map(HandlerRegistry::<Key<?>>typed).collect(Collectors.toSet()),
            supported(events, unwrapTypes).stream().map(HandlerRegistry::<Event>typed).collect(Collectors.toSet())
        );
    }

    public Registered all() {
        return new Registered(
            actions.keySet().stream().map(HandlerRegistry::<Action<?>>typed).collect(Collectors.toSet()),
            keys.keySet().stream().map(HandlerRegistry::<Key<?>>typed).collect(Collectors.toSet()),
            events.keySet().stream().map(HandlerRegistry::<Event>typed).collect(Collectors.toSet())
        );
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
