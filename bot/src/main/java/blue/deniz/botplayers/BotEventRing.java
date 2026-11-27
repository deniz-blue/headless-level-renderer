package blue.deniz.botplayers;

import java.util.Arrays;
import java.util.List;

final class BotEventRing {
    private final BotEvent[] slots;
    private volatile long written;

    BotEventRing(int capacity) {
        this.slots = new BotEvent[capacity];
    }

    void add(BotEvent event) {
        long index = written;
        slots[(int) (index % slots.length)] = event;
        written = index + 1;
    }

    long written() {
        return written;
    }

    BotEventPage read(long since, int limit) {
        long end = written;
        long cursor = Math.max(0, Math.min(since, end));
        long start = Math.max(cursor, end - slots.length);
        long stop = Math.min(end, start + limit);
        BotEvent[] copy = new BotEvent[(int) (stop - start)];
        for (long index = start; index < stop; index++) {
            copy[(int) (index - start)] = slots[(int) (index % slots.length)];
        }
        long firstUntouched = Math.min(stop, Math.max(start, written - slots.length + 1));
        List<BotEvent> kept = Arrays.asList(copy).subList((int) (firstUntouched - start), copy.length);
        return new BotEventPage(List.copyOf(kept), stop, firstUntouched - cursor);
    }
}
