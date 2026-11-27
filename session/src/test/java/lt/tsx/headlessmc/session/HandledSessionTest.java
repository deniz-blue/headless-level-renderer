package lt.tsx.headlessmc.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Key;
import lt.tsx.headlessmc.api.Subscription;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HandledSessionTest {
    record Echo(String text) implements Action<String> {
    }

    record Count() implements Key<Integer> {
    }

    record NeverAnswered() implements Key<Integer> {
    }

    record Ping(int number) implements Event {
    }

    record Unregistered() implements Action<Void> {
    }

    static final class Engine {
    }

    private final ExecutorService game = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "test game thread"));
    private final List<Consumer<? super Ping>> publishers = new CopyOnWriteArrayList<>();

    private HandlerRegistry registry() {
        HandlerRegistry registry = new HandlerRegistry();
        registry.onAction(Echo.class, Engine.class, (session, echo) -> CompletableFuture.completedFuture(Thread.currentThread().getName() + ":" + echo.text()));
        registry.onRead(Count.class, Engine.class, (session, key) -> CompletableFuture.completedFuture(3));
        registry.onRead(NeverAnswered.class, Engine.class, (session, key) -> new CompletableFuture<>());
        registry.publishes(Ping.class, Engine.class, (session, publish) -> {
            publishers.add(publish);
            return () -> publishers.remove(publish);
        });
        return registry;
    }

    private final class TestSession extends HandledSession {
        private final Set<Class<?>> unwrapTypes;

        TestSession(Set<Class<?>> unwrapTypes) {
            super("test", registry());
            this.unwrapTypes = unwrapTypes;
        }

        @Override
        protected Set<Class<?>> unwrapTypes() {
            return unwrapTypes;
        }

        @Override
        protected java.util.concurrent.Executor gameThread() {
            return game;
        }

        @Override
        protected boolean onGameThread() {
            return Thread.currentThread().getName().equals("test game thread");
        }

        @Override
        protected void listenerFailed(Event event, Throwable failure) {
        }

        @Override
        public <T> Optional<T> unwrap(Class<T> type) {
            return Optional.empty();
        }
    }

    @AfterEach
    void stopGameThread() {
        game.shutdownNow();
    }

    @Test
    void actionsRunOnTheGameThread() throws Exception {
        assertEquals("test game thread:hi", new TestSession(Set.of(Engine.class)).perform(new Echo("hi")).toCompletableFuture().get(5, TimeUnit.SECONDS));
    }

    @Test
    void readWaitsForTheValue() {
        assertEquals(3, new TestSession(Set.of(Engine.class)).read(new Count()));
    }

    @Test
    void readOnTheGameThreadIsRefused() throws Exception {
        TestSession session = new TestSession(Set.of(Engine.class));
        ExecutionException failure = assertThrows(ExecutionException.class, () -> game.submit(() -> session.read(new Count())).get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof IllegalStateException);
    }

    @Test
    void sessionWithoutTheRequiredObjectDoesNotSupportTheAction() {
        TestSession session = new TestSession(Set.of());
        assertTrue(session.registered().actions().isEmpty());
        ExecutionException failure = assertThrows(ExecutionException.class, () -> session.perform(new Echo("hi")).toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof UnsupportedOperationException);
        ExecutionException unregistered = assertThrows(ExecutionException.class,
            () -> new TestSession(Set.of(Engine.class)).perform(new Unregistered()).toCompletableFuture().get(5, TimeUnit.SECONDS));
        assertTrue(unregistered.getCause() instanceof UnsupportedOperationException);
    }

    @Test
    void registeredListsWhatTheSessionSupports() {
        TestSession session = new TestSession(Set.of(Engine.class));
        assertEquals(Set.of(Echo.class), session.registered().actions());
        assertEquals(Set.of(Count.class, NeverAnswered.class), session.registered().keys());
        assertEquals(Set.of(Ping.class), session.registered().events());
    }

    @Test
    void eventSourceStartsOnFirstSubscribeAndStopsOnClose() throws Exception {
        TestSession session = new TestSession(Set.of(Engine.class));
        List<Integer> received = new CopyOnWriteArrayList<>();
        Subscription subscription = session.subscribe(Ping.class, ping -> received.add(ping.number()));
        session.subscribe(Ping.class, ping -> received.add(-ping.number()));
        session.perform(new Echo("after start")).toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(1, publishers.size());
        publishers.getFirst().accept(new Ping(1));
        subscription.close();
        publishers.getFirst().accept(new Ping(2));
        assertEquals(List.of(1, -1, -2), received);
        session.close();
        game.submit(() -> { }).get(5, TimeUnit.SECONDS);
        assertTrue(publishers.isEmpty());
    }

    @Test
    void closingFailsPendingReadsAndLaterCalls() throws Exception {
        TestSession session = new TestSession(Set.of(Engine.class));
        CompletableFuture<Integer> pending = CompletableFuture.supplyAsync(() -> session.read(new NeverAnswered()));
        Thread.sleep(100);
        session.close();
        ExecutionException failure = assertThrows(ExecutionException.class, () -> pending.get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof IllegalStateException);
        assertThrows(ExecutionException.class, () -> session.perform(new Echo("late")).toCompletableFuture().get(5, TimeUnit.SECONDS));
    }
}
