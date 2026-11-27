package lt.tsx.headlessmc.server;

import com.mojang.logging.LogUtils;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

public final class LevelSession extends HandledSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Class<?>> UNWRAP_TYPES = Set.of(ServerLevel.class, MinecraftServer.class, RegistryAccess.class);
    private final ServerLevel level;

    public LevelSession(ServerLevel level, HandlerRegistry handlers) {
        super(level.dimension().location().toString(), handlers);
        this.level = level;
    }

    @Override
    protected Set<Class<?>> unwrapTypes() {
        return UNWRAP_TYPES;
    }

    @Override
    protected Executor gameThread() {
        return level.getServer();
    }

    @Override
    protected boolean onGameThread() {
        return level.getServer().isSameThread();
    }

    @Override
    protected void listenerFailed(Event event, Throwable failure) {
        LOGGER.error("{} listener failed on {}", name(), event.getClass().getSimpleName(), failure);
    }

    @Override
    public <T> Optional<T> unwrap(Class<T> type) {
        Object value = null;
        if (type == ServerLevel.class) value = level;
        else if (type == MinecraftServer.class) value = level.getServer();
        else if (type == RegistryAccess.class) value = level.registryAccess();
        return Optional.ofNullable(value).map(type::cast);
    }
}
