package lt.tsx.headlessmc.api;

import java.util.concurrent.CompletionStage;

public interface Registry {
    <K extends Key<V>, V> void onRead(Class<K> key, Class<?> requiredUnwrap, ReadHandler<K, V> handler);

    @FunctionalInterface
    interface ReadHandler<K extends Key<V>, V> {
        CompletionStage<V> read(Session session, K key);
    }
}
