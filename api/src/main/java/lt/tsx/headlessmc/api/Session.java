package lt.tsx.headlessmc.api;

import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

public interface Session {
    String name();

    <R> CompletionStage<R> perform(Action<R> action);

    <V> V read(Key<V> key);

    <E extends Event> Subscription subscribe(Class<E> event, Consumer<? super E> listener);

    <T> Optional<T> unwrap(Class<T> type);

    Registered registered();
}
