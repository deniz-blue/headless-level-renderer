package lt.tsx.headlessmc.client;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Optional;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.http.SessionDirectory;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.network.Connection;
import org.slf4j.Logger;

public final class ClientSessions implements SessionDirectory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile JoinedServerSession joined;

    public static Optional<JoinedServerSession> joined() {
        return Optional.ofNullable(joined);
    }

    static void loggedIn(String name, Connection connection, HandlerRegistry handlers) {
        JoinedServerSession current = joined;
        if (current != null && current.connection() == connection) return;
        if (current != null) current.close();
        joined = new JoinedServerSession(name, connection, handlers);
        LOGGER.info("HeadlessMC session {} joined {}", name, connection.getLoggableAddress(true));
    }

    static void loggedOut() {
        JoinedServerSession current = joined;
        joined = null;
        if (current == null) return;
        current.close();
        LOGGER.info("HeadlessMC session {} left", current.name());
    }

    @Override
    public Optional<Session> find(String name) {
        return joined().filter(session -> session.name().equals(name)).map(Session.class::cast);
    }

    @Override
    public List<String> names() {
        return joined().map(session -> List.of(session.name())).orElse(List.of());
    }
}
