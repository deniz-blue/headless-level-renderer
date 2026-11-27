package lt.tsx.headlessmc.server;

import java.util.Map;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

public final class LevelSession extends HandledSession {
    public LevelSession(ServerLevel level, HandlerRegistry handlers) {
        super(level.dimension().location().toString(), handlers, level.getServer(), level.getServer()::isSameThread, Map.of(
            ServerLevel.class, () -> level,
            MinecraftServer.class, level::getServer,
            RegistryAccess.class, level::registryAccess
        ));
    }
}
