package lt.tsx.hlr.companion;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.StreamSupport;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelView;
import lt.tsx.hlr.api.ViewableLevel;
import lt.tsx.hlr.api.ViewableLevels;
import lt.tsx.hlr.render.LevelViews;
import lt.tsx.hlr.render.PictureViews;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

final class ServerViewableLevels implements ViewableLevels {
    private final MinecraftServer server;

    private record ServerViewableLevel(ServerLevel level) implements ViewableLevel {
        @Override
        public String id() {
            return level.dimension().location().toString();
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
        public LevelView openViewForPicture(CameraPose pose) {
            return PictureViews.borrow(level, pose);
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
        return StreamSupport.stream(server.getAllLevels().spliterator(), false).map(level -> level.dimension().location().toString()).toList();
    }

    @Override
    public Optional<ViewableLevel> find(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return Optional.empty();
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, location);
        return Optional.ofNullable(server.getLevel(dimension)).map(ServerViewableLevel::new);
    }
}
