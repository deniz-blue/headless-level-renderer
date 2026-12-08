package lt.tsx.headlessmc.server;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import lt.tsx.headlessmc.http.LevelPicture;
import lt.tsx.headlessmc.http.PictureRequest;
import lt.tsx.headlessmc.http.PictureSource;
import lt.tsx.headlessmc.http.PictureSources;
import lt.tsx.headlessmc.render.CameraPose;
import lt.tsx.headlessmc.render.Image;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

final class ServerPictureSources implements PictureSources {
    private final MinecraftServer server;

    ServerPictureSources(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public List<String> names() {
        return StreamSupport.stream(server.getAllLevels().spliterator(), false).map(level -> level.dimension().location().toString()).toList();
    }

    @Override
    public Optional<PictureSource> find(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null) return Optional.empty();
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, id);
        return Optional.ofNullable(server.getLevel(dimension)).map(level -> request -> takePicture(level, request));
    }

    private CompletableFuture<Image> takePicture(ServerLevel level, PictureRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            CameraPose pose = request.pose().orElseThrow(
                () -> new IllegalArgumentException(level.dimension().location() + " has no player, so a Picture needs a camera")
            );
            return LevelPicture.take(level, pose, request);
        }, server).thenCompose(Function.identity());
    }
}
