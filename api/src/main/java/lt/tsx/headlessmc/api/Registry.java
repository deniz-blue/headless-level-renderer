package lt.tsx.headlessmc.api;

import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

public interface Registry {
    <K extends Key<V>, V> void onRead(Class<K> key, Class<?> requiredUnwrap, ReadHandler<K, V> handler);

    <E extends Event> void publishes(Class<E> event, Class<?> requiredUnwrap, EventSource<E> source);

    @FunctionalInterface
    interface ReadHandler<K extends Key<V>, V> {
        CompletionStage<V> read(Session session, K key);
    }

    @FunctionalInterface
    interface EventSource<E extends Event> {
        Subscription start(Session session, Consumer<? super E> publish);
    }
}
