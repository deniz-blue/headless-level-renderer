package lt.tsx.headlessmc.session;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Registered;
import lt.tsx.headlessmc.api.Registry.ReadHandler;
import lt.tsx.headlessmc.api.Session;

public class HandledSession implements Session {
    private final String name;
    private final HandlerRegistry handlers;
    private final Executor gameThread;
    private final BooleanSupplier onGameThread;
    private final Map<Class<?>, Supplier<?>> unwraps;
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
    public final <V> V read(Key<V> key) {
        if (onGameThread.getAsBoolean()) throw new IllegalStateException(name + ": read waits for the game thread, so it cannot run on it");
        if (closed) throw closedFailure();
        ReadHandler<Key<V>, V> handler = handlers.<Key<V>, V>readHandler(key.getClass(), unwraps.keySet()).orElseThrow(() -> unsupported(key.getClass()));
        CompletableFuture<V> value = CompletableFuture.supplyAsync(() -> handler.read(this, key), gameThread).thenCompose(stage -> stage);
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
    public final <T> Optional<T> unwrap(Class<T> type) {
        return Optional.ofNullable(unwraps.get(type)).map(Supplier::get).map(type::cast);
    }

    @Override
    public final Registered registered() {
        return handlers.registeredFor(unwraps.keySet());
    }

    public void close() {
        closed = true;
        pendingReads.forEach(read -> read.completeExceptionally(closedFailure()));
    }

    private IllegalStateException closedFailure() {
        return new IllegalStateException("session " + name + " is closed");
    }

    private UnsupportedOperationException unsupported(Class<?> type) {
        return new UnsupportedOperationException("session " + name + " does not support " + type.getSimpleName()
            + "; it supports " + registered().keys().stream().map(Class::getSimpleName).sorted().toList());
    }
}
