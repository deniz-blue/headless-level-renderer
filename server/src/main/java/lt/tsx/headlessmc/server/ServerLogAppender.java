package lt.tsx.headlessmc.server;

import java.io.PrintWriter;
import java.io.StringWriter;
import lt.tsx.headlessmc.mcp.ServerLogRing;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

public final class ServerLogAppender extends AbstractAppender {
    private final ServerLogRing ring;

    private ServerLogAppender(ServerLogRing ring) {
        super("McpServerLog", null, null, true, Property.EMPTY_ARRAY);
        this.ring = ring;
    }

    public static void install(ServerLogRing ring) {
        ServerLogAppender appender = new ServerLogAppender(ring);
        appender.start();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        context.getConfiguration().getRootLogger().addAppender(appender, null, null);
        context.updateLoggers();
    }

    @Override
    public void append(LogEvent event) {
        ring.add(new ServerLogRing.LogLine(
            event.getTimeMillis(), event.getLevel().name(), event.getThreadName(), event.getLoggerName(),
            event.getMessage().getFormattedMessage(), event.getThrown() == null ? null : stackTrace(event.getThrown())
        ));
    }

    private static String stackTrace(Throwable thrown) {
        StringWriter text = new StringWriter();
        thrown.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
