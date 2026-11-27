package blue.deniz.headlessrenderer.server.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ServerLogRingTest {
    private static ServerLogRing.LogLine line(String message, String exception) {
        return new ServerLogRing.LogLine(0, "INFO", "main", "test", message, exception);
    }

    private static ServerLogRing ringHolding(int capacity, int lines) {
        ServerLogRing ring = new ServerLogRing(capacity);
        for (int index = 0; index < lines; index++) ring.add(line("line " + index, index % 3 == 0 ? "trace " + index : null));
        return ring;
    }

    @Test
    void readsFromTheCursorAndReturnsTheNext() {
        ServerLogRing.LogPage page = ringHolding(10, 6).read(2, 3, false);
        assertEquals("line 2", page.lines().getFirst().message());
        assertEquals(3, page.lines().size());
        assertEquals(5, page.next());
        assertEquals(0, page.dropped());
    }

    @Test
    void countsLinesOverwrittenSinceTheCursor() {
        ServerLogRing.LogPage page = ringHolding(4, 10).read(0, 100, false);
        assertEquals(6, page.dropped());
        assertEquals("line 6", page.lines().getFirst().message());
        assertEquals(10, page.next());
    }

    @Test
    void exceptionsOnlyKeepsLinesWithAnException() {
        ServerLogRing.LogPage page = ringHolding(20, 10).read(0, 100, true);
        assertEquals(4, page.lines().size());
        assertEquals("trace 9", page.lines().getLast().exception());
        assertEquals(10, page.next());
    }

    @Test
    void cursorPastTheEndReadsNothing() {
        ServerLogRing.LogPage page = ringHolding(4, 3).read(50, 10, false);
        assertEquals(0, page.lines().size());
        assertEquals(3, page.next());
    }
}
