package lt.tsx.headlessmc.mcp;

import java.util.Arrays;
import java.util.List;

public final class EventRing<T> {
    private final Object[] slots;
    private volatile long written;

    public record Page<T>(List<T> items, long next, long dropped) {
    }

    public EventRing(int capacity) {
        this.slots = new Object[capacity];
    }

    public synchronized void add(T item) {
        long index = written;
        slots[(int) (index % slots.length)] = item;
        written = index + 1;
    }

    public long written() {
        return written;
    }

    @SuppressWarnings("unchecked")
    public Page<T> read(long since, int limit) {
        long end = written;
        long cursor = Math.max(0, Math.min(since, end));
        long start = Math.max(cursor, end - slots.length);
        long stop = Math.min(end, start + limit);
        Object[] copy = new Object[(int) (stop - start)];
        for (long index = start; index < stop; index++) {
            copy[(int) (index - start)] = slots[(int) (index % slots.length)];
        }
        long firstUntouched = Math.min(stop, Math.max(start, written - slots.length + 1));
        List<T> kept = (List<T>) Arrays.asList(copy).subList((int) (firstUntouched - start), copy.length);
        return new Page<>(List.copyOf(kept), stop, firstUntouched - cursor);
    }
}
