package lt.tsx.hlr.companion;

import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.ViewableLevels;
import lt.tsx.hlr.companion.http.CompanionEndpoint;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelData;

public final class CompanionServer implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        AtomicReference<CompanionEndpoint> endpoint = new AtomicReference<>();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ViewableLevels levels = new ServerViewableLevels(server);
            CompanionEndpoint.startFromConfig(server.getServerDirectory().toAbsolutePath(), levels).ifPresent(started -> {
                started.stopWhenProcessExits();
                endpoint.set(started);
                LevelData.RespawnData respawn = server.getRespawnData();
                BlockPos spawn = respawn.pos();
                levels.find(respawn.dimension().identifier().toString())
                    .ifPresent(level -> started.takeWarmUpPicture(level, spawn.getX(), spawn.getY(), spawn.getZ()));
            });
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            CompanionEndpoint stopping = endpoint.getAndSet(null);
            if (stopping != null) stopping.stop();
        });
    }
}
