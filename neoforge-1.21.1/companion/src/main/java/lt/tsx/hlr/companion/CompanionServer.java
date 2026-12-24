package lt.tsx.hlr.companion;

import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.api.ViewableLevels;
import lt.tsx.hlr.companion.http.CompanionEndpoint;
import lt.tsx.hlr.render.server.ClientClassesOnServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod(value = CompanionMod.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class CompanionServer {
    public CompanionServer() {
        if (!ClientClassesOnServer.areInstalled()) return;
        AtomicReference<CompanionEndpoint> endpoint = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            MinecraftServer server = event.getServer();
            ViewableLevels levels = new ServerViewableLevels(server);
            CompanionEndpoint.startFromConfig(server.getServerDirectory().toAbsolutePath(), levels).ifPresent(started -> {
                started.stopWhenProcessExits();
                endpoint.set(started);
                BlockPos spawn = server.overworld().getSharedSpawnPos();
                levels.find(Level.OVERWORLD.location().toString())
                    .ifPresent(overworld -> started.takeWarmUpPicture(overworld, spawn.getX(), spawn.getY(), spawn.getZ()));
            });
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            CompanionEndpoint stopping = endpoint.getAndSet(null);
            if (stopping != null) stopping.stop();
        });
    }
}
