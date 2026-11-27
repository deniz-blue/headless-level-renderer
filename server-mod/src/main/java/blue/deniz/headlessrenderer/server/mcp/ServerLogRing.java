package blue.deniz.headlessrenderer.server.mcp;

import java.util.ArrayList;
import java.util.List;

public final class ServerLogRing {
    private final LogLine[] lines;
    private long written;

    public record LogLine(long time, String level, String thread, String logger, String message, String exception) {
    }

    public record LogPage(List<LogLine> lines, long next, long dropped) {
    }

    public ServerLogRing(int capacity) {
        this.lines = new LogLine[capacity];
    }

    synchronized void add(LogLine line) {
        lines[(int) (written % lines.length)] = line;
        written++;
    }

    synchronized LogPage read(long since, int limit, boolean exceptionsOnly) {
        long cursor = Math.max(0, Math.min(since, written));
        long first = Math.max(cursor, written - lines.length);
        List<LogLine> page = new ArrayList<>();
        long index = first;
        for (; index < written && page.size() < limit; index++) {
            LogLine line = lines[(int) (index % lines.length)];
            if (!exceptionsOnly || line.exception() != null) page.add(line);
        }
        return new LogPage(page, index, first - cursor);
    }
}
