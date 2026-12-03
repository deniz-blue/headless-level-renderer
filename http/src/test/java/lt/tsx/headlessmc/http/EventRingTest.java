package lt.tsx.headlessmc.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class EventRingTest {
    private static EventRing<Long> ringHolding(int capacity, int events) {
        EventRing<Long> ring = new EventRing<>(capacity);
        for (int index = 0; index < events; index++) ring.add((long) index);
        return ring;
    }

    @Test
    void emptyRingReturnsEmptyPage() {
        EventRing.Page<Long> page = new EventRing<Long>(4).read(0, 10);
        assertTrue(page.items().isEmpty());
        assertEquals(0, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void readsEverythingFromTheStart() {
        EventRing.Page<Long> page = ringHolding(8, 3).read(0, 10);
        assertEquals(3, page.items().size());
        assertEquals(2, page.items().get(2).longValue());
        assertEquals(3, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void limitStopsThePageAndNextContinuesIt() {
        EventRing<Long> ring = ringHolding(8, 5);
        EventRing.Page<Long> first = ring.read(0, 2);
        EventRing.Page<Long> second = ring.read(first.next(), 10);
        assertEquals(2, first.items().size());
        assertEquals(2, first.next());
        assertEquals(3, second.items().size());
        assertEquals(2, second.items().get(0).longValue());
    }

    @Test
    void readingAtTheEndReturnsNothingNew() {
        EventRing<Long> ring = ringHolding(8, 3);
        EventRing.Page<Long> page = ring.read(ring.read(0, 10).next(), 10);
        assertTrue(page.items().isEmpty());
        assertEquals(3, page.next());
    }

    @Test
    void cursorPastTheEndIsClampedToTheEnd() {
        EventRing.Page<Long> page = ringHolding(8, 3).read(100, 10);
        assertTrue(page.items().isEmpty());
        assertEquals(3, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void overwrittenEventsAreCountedAsDropped() {
        EventRing.Page<Long> page = ringHolding(4, 10).read(0, 100);
        assertEquals(10, page.next());
        assertEquals(10, page.dropped() + page.items().size());
        assertEquals(9, page.items().get(page.items().size() - 1).longValue());
        assertEquals(page.dropped(), page.items().get(0).longValue());
    }

    @Test
    void concurrentWriterNeverLetsAReaderSeeAnOverwrittenEvent() throws InterruptedException {
        int total = 300_000;
        EventRing<Long> ring = new EventRing<Long>(64);
        AtomicBoolean writerDone = new AtomicBoolean();
        Thread writer = new Thread(() -> {
            for (long index = 0; index < total; index++) ring.add(index);
            writerDone.set(true);
        });
        writer.start();
        long cursor = 0;
        while (cursor < total) {
            boolean writerWasDone = writerDone.get();
            EventRing.Page<Long> page = ring.read(cursor, 40);
            for (int position = 0; position < page.items().size(); position++) {
                assertEquals(cursor + page.dropped() + position, page.items().get(position).longValue());
            }
            assertEquals(cursor + page.dropped() + page.items().size(), page.next());
            cursor = page.next();
            if (writerWasDone && page.items().isEmpty()) break;
        }
        writer.join();
        assertEquals(total, cursor);
    }
}
