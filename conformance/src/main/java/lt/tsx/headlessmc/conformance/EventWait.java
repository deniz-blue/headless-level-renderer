package lt.tsx.headlessmc.conformance;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.api.Subscription;

public final class EventWait {
    public static final Duration TIMEOUT = Duration.ofSeconds(10);

    private EventWait() {
    }

    public static <E extends Event> E after(Session session, Class<E> type, Predicate<? super E> matches, ThrowingRunnable trigger) throws Exception {
        CompletableFuture<E> found = new CompletableFuture<>();
        try (Subscription ignored = session.subscribe(type, event -> {
            if (matches.test(event)) found.complete(event);
        })) {
            trigger.run();
            return found.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("no matching " + type.getSimpleName() + " within " + TIMEOUT.toSeconds() + " s");
        }
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }
}
