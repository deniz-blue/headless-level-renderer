package blue.deniz.botplayers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class BotEventRingTest {
    private static BotEvent eventAt(long index) {
        return BotEvent.typeOnly(index, "test");
    }

    private static BotEventRing ringHolding(int capacity, int events) {
        BotEventRing ring = new BotEventRing(capacity);
        for (int index = 0; index < events; index++) ring.add(eventAt(index));
        return ring;
    }

    @Test
    void emptyRingReturnsEmptyPage() {
        BotEventPage page = new BotEventRing(4).read(0, 10);
        assertTrue(page.events().isEmpty());
        assertEquals(0, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void readsEverythingFromTheStart() {
        BotEventPage page = ringHolding(8, 3).read(0, 10);
        assertEquals(3, page.events().size());
        assertEquals(2, page.events().get(2).serverTick());
        assertEquals(3, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void limitStopsThePageAndNextContinuesIt() {
        BotEventRing ring = ringHolding(8, 5);
        BotEventPage first = ring.read(0, 2);
        BotEventPage second = ring.read(first.next(), 10);
        assertEquals(2, first.events().size());
        assertEquals(2, first.next());
        assertEquals(3, second.events().size());
        assertEquals(2, second.events().get(0).serverTick());
    }

    @Test
    void readingAtTheEndReturnsNothingNew() {
        BotEventRing ring = ringHolding(8, 3);
        BotEventPage page = ring.read(ring.read(0, 10).next(), 10);
        assertTrue(page.events().isEmpty());
        assertEquals(3, page.next());
    }

    @Test
    void cursorPastTheEndIsClampedToTheEnd() {
        BotEventPage page = ringHolding(8, 3).read(100, 10);
        assertTrue(page.events().isEmpty());
        assertEquals(3, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void overwrittenEventsAreCountedAsDropped() {
        BotEventPage page = ringHolding(4, 10).read(0, 100);
        assertEquals(10, page.next());
        assertEquals(10, page.dropped() + page.events().size());
        assertEquals(9, page.events().get(page.events().size() - 1).serverTick());
        assertEquals(page.dropped(), page.events().get(0).serverTick());
    }

    @Test
    void concurrentWriterNeverLetsAReaderSeeAnOverwrittenEvent() throws InterruptedException {
        int total = 300_000;
        BotEventRing ring = new BotEventRing(64);
        AtomicBoolean writerDone = new AtomicBoolean();
        Thread writer = new Thread(() -> {
            for (long index = 0; index < total; index++) ring.add(eventAt(index));
            writerDone.set(true);
        });
        writer.start();
        long cursor = 0;
        while (cursor < total) {
            BotEventPage page = ring.read(cursor, 40);
            for (int position = 0; position < page.events().size(); position++) {
                assertEquals(cursor + page.dropped() + position, page.events().get(position).serverTick());
            }
            assertEquals(cursor + page.dropped() + page.events().size(), page.next());
            cursor = page.next();
            if (writerDone.get() && page.events().isEmpty()) break;
        }
        writer.join();
        assertEquals(total, cursor);
    }
}
