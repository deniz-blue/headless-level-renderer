package lt.tsx.headlessmc.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.http.SessionDirectory;
import lt.tsx.headlessmc.server.bot.BotSession;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class ServerSessions implements SessionDirectory {
    private static final Map<ResourceKey<Level>, LevelSession> LEVELS = new ConcurrentHashMap<>();
    private final MinecraftServer server;

    public ServerSessions(MinecraftServer server) {
        this.server = server;
    }

    public static CompletableFuture<BotSession> spawnBot(MinecraftServer server, String name, Vec3 position) {
        return Bots.spawn(server, name, position, HeadlessMcServer.handlers());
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
        Optional<BotSession> bot = Bots.find(name);
        if (bot.isPresent()) return Optional.of(bot.get());
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) return Optional.empty();
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, id))).map(ServerSessions::level);
    }

    @Override
    public List<String> names() {
        List<String> names = new ArrayList<>();
        Bots.all().forEach(bot -> names.add(bot.name()));
        server.getAllLevels().forEach(level -> names.add(level.dimension().location().toString()));
        return names;
    }
}
