package lt.tsx.headlessmc.session;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Registry.ActionHandler;
import lt.tsx.headlessmc.api.Registry.EventSource;
import lt.tsx.headlessmc.api.Registry.ReadHandler;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.api.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HandledSession implements Session {
    private static final Logger LOGGER = LoggerFactory.getLogger(HandledSession.class);
    private final String name;
    private final HandlerRegistry handlers;
    private final Executor gameThread;
    private final BooleanSupplier onGameThread;
    private final Map<Class<?>, Supplier<?>> unwraps;
    private final Map<Class<?>, Listeners<?>> listenersByEvent = new ConcurrentHashMap<>();
    private final Set<CompletableFuture<?>> pendingReads = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    public HandledSession(String name, HandlerRegistry handlers, Executor gameThread, BooleanSupplier onGameThread, Map<Class<?>, Supplier<?>> unwraps) {
        this.name = name;
        this.handlers = handlers;
        this.gameThread = gameThread;
        this.onGameThread = onGameThread;
        this.unwraps = unwraps;
    }

    @Override
    public final String name() {
        return name;
    }

    @Override
    public final <R> CompletionStage<R> perform(Action<R> action) {
        if (closed) return CompletableFuture.failedFuture(closedFailure());
        ActionHandler<Action<R>, R> handler = handlers.<Action<R>, R>actionHandler(action.getClass(), unwraps.keySet()).orElse(null);
        if (handler == null) return CompletableFuture.failedFuture(unsupported(action.getClass()));
        return onGame(() -> handler.perform(this, action));
    }

    @Override
    public final <V> V read(Key<V> key) {
        if (onGameThread.getAsBoolean()) throw new IllegalStateException(name + ": read waits for the game thread, so it cannot run on it");
        if (closed) throw closedFailure();
        ReadHandler<Key<V>, V> handler = handlers.<Key<V>, V>readHandler(key.getClass(), unwraps.keySet()).orElseThrow(() -> unsupported(key.getClass()));
        CompletableFuture<V> value = onGame(() -> handler.read(this, key)).toCompletableFuture();
        pendingReads.add(value);
        if (closed) value.completeExceptionally(closedFailure());
        try {
            return value.join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
        } finally {
            pendingReads.remove(value);
        }
    }

    @Override
    public final <E extends Event> Subscription subscribe(Class<E> event, Consumer<? super E> listener) {
        if (closed) throw closedFailure();
        EventSource<E> source = handlers.eventSource(event, unwraps.keySet()).orElseThrow(() -> unsupported(event));
        Listeners<E> listeners = listeners(event);
        listeners.consumers.add(listener);
        listeners.startOnce(source);
        return () -> listeners.consumers.remove(listener);
    }

    @Override
    public final <T> Optional<T> unwrap(Class<T> type) {
        return Optional.ofNullable(unwraps.get(type)).map(Supplier::get).map(type::cast);
    }

    @Override
    public final Registered registered() {
        return handlers.registeredFor(unwraps.keySet());
    }

    public void close() {
        closed = true;
        listenersByEvent.values().forEach(Listeners::stop);
        listenersByEvent.clear();
        pendingReads.forEach(read -> read.completeExceptionally(closedFailure()));
    }

    @SuppressWarnings("unchecked")
    private <E extends Event> Listeners<E> listeners(Class<E> event) {
        return (Listeners<E>) listenersByEvent.computeIfAbsent(event, ignored -> new Listeners<E>());
    }

    private <T> CompletableFuture<T> onGame(Supplier<CompletionStage<T>> work) {
        if (onGameThread.getAsBoolean()) {
            try {
                return work.get().toCompletableFuture();
            } catch (RuntimeException e) {
                return CompletableFuture.failedFuture(e);
            }
        }
        try {
            return CompletableFuture.supplyAsync(work, gameThread).thenCompose(stage -> stage);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private IllegalStateException closedFailure() {
        return new IllegalStateException("session " + name + " is closed");
    }

    private UnsupportedOperationException unsupported(Class<?> type) {
        return new UnsupportedOperationException("session " + name + " does not support " + type.getSimpleName() + "; it supports " + describe(registered()));
    }

    private static String describe(Registered registered) {
        return List.of(registered.actions(), registered.keys(), registered.events()).stream()
            .flatMap(Set::stream).map(Class::getSimpleName).sorted().toList().toString();
    }

    private final class Listeners<E extends Event> {
        private final List<Consumer<? super E>> consumers = new CopyOnWriteArrayList<>();
        private CompletableFuture<Subscription> started;

        private synchronized void startOnce(EventSource<E> source) {
            if (started == null) started = onGame(() -> CompletableFuture.completedFuture(source.start(HandledSession.this, this::publish)));
        }

        private void publish(E event) {
            for (Consumer<? super E> consumer : consumers) {
                try {
                    consumer.accept(event);
                } catch (RuntimeException e) {
                    LOGGER.error("{} listener failed on {}", name, event.getClass().getSimpleName(), e);
                }
            }
        }

        private synchronized void stop() {
            consumers.clear();
            if (started != null) started.thenAccept(Subscription::close);
        }
    }
}
