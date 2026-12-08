package lt.tsx.headlessmc.server;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.StreamSupport;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.http.SessionDirectory;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public final class ServerSessions implements SessionDirectory {
    private static final Map<ResourceKey<Level>, LevelSession> LEVELS = new ConcurrentHashMap<>();
    private final MinecraftServer server;

    public ServerSessions(MinecraftServer server) {
        this.server = server;
    }

    public static LevelSession level(ServerLevel level) {
        return LEVELS.computeIfAbsent(level.dimension(), ignored -> new LevelSession(level, HeadlessMcServer.handlers()));
    }

    public static void closeLevels() {
        LEVELS.values().forEach(LevelSession::close);
        LEVELS.clear();
    }

    @Override
    public Optional<Session> find(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) return Optional.empty();
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, id))).map(ServerSessions::level);
    }

    @Override
    public List<String> names() {
        return StreamSupport.stream(server.getAllLevels().spliterator(), false).map(level -> level.dimension().location().toString()).toList();
    }
}
