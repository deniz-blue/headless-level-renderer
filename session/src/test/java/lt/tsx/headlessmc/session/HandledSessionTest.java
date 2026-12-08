package lt.tsx.headlessmc.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lt.tsx.headlessmc.api.Key;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HandledSessionTest {
    record ThreadName() implements Key<String> {
    }

    record Count() implements Key<Integer> {
    }

    record NeverAnswered() implements Key<Integer> {
    }

    record Unregistered() implements Key<Void> {
    }

    static final class Engine {
    }

    private final ExecutorService game = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "test game thread"));

    private HandlerRegistry registry() {
        HandlerRegistry registry = new HandlerRegistry();
        registry.onRead(ThreadName.class, Engine.class, (session, key) -> CompletableFuture.completedFuture(Thread.currentThread().getName()));
        registry.onRead(Count.class, Engine.class, (session, key) -> CompletableFuture.completedFuture(3));
        registry.onRead(NeverAnswered.class, Engine.class, (session, key) -> new CompletableFuture<>());
        return registry;
    }

    private final class TestSession extends HandledSession {
        TestSession(Set<Class<?>> unwrapTypes) {
            super("test", registry(), game, () -> Thread.currentThread().getName().equals("test game thread"),
                unwrapTypes.stream().collect(Collectors.toMap(type -> type, type -> () -> null)));
        }
    }

    @AfterEach
    void stopGameThread() {
        game.shutdownNow();
    }

    @Test
    void readsRunOnTheGameThread() {
        assertEquals("test game thread", new TestSession(Set.of(Engine.class)).read(new ThreadName()));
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
    void sessionWithoutTheRequiredObjectDoesNotSupportTheKey() {
        TestSession session = new TestSession(Set.of());
        assertTrue(session.registered().keys().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> session.read(new Count()));
        assertThrows(UnsupportedOperationException.class, () -> new TestSession(Set.of(Engine.class)).read(new Unregistered()));
    }

    @Test
    void registeredListsWhatTheSessionSupports() {
        TestSession session = new TestSession(Set.of(Engine.class));
        assertEquals(Set.of(ThreadName.class, Count.class, NeverAnswered.class), session.registered().keys());
    }

    @Test
    void closingFailsPendingReadsAndLaterCalls() throws Exception {
        TestSession session = new TestSession(Set.of(Engine.class));
        CompletableFuture<Integer> pending = CompletableFuture.supplyAsync(() -> session.read(new NeverAnswered()));
        Thread.sleep(100);
        session.close();
        ExecutionException failure = assertThrows(ExecutionException.class, () -> pending.get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof IllegalStateException);
        assertThrows(IllegalStateException.class, () -> session.read(new Count()));
    }
}
