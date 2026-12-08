package lt.tsx.headlessmc.server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.StreamSupport;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelView;
import lt.tsx.headlessmc.api.ViewableLevel;
import lt.tsx.headlessmc.api.ViewableLevels;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

final class ServerViewableLevels implements ViewableLevels {
    private final MinecraftServer server;

    private record ServerViewableLevel(ServerLevel level) implements ViewableLevel {
        @Override
        public String id() {
            return level.dimension().identifier().toString();
        }

        @Override
        public Executor levelThread() {
            return level.getServer();
        }

        @Override
        public LevelView openView() {
            return LevelViews.open(level);
        }

        @Override
        public Optional<CameraPose> playerEyes() {
            return Optional.empty();
        }
    }

    ServerViewableLevels(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public List<String> ids() {
        return StreamSupport.stream(server.getAllLevels().spliterator(), false).map(level -> level.dimension().identifier().toString()).toList();
    }

    @Override
    public Optional<ViewableLevel> find(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) return Optional.empty();
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, identifier);
        return Optional.ofNullable(server.getLevel(dimension)).map(ServerViewableLevel::new);
    }
}
