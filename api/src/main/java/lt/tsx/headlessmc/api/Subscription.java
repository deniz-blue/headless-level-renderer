package lt.tsx.headlessmc.api;

public interface Subscription extends AutoCloseable {
    @Override
    void close();
}
