package lt.tsx.hlr.companion;

import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.companion.http.CompanionEndpoint;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

@Mod(value = CompanionMod.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class CompanionServer {
    public CompanionServer() {
        AtomicReference<CompanionEndpoint> endpoint = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            CompanionEndpoint.startFromConfig(event.getServer().getServerDirectory().toAbsolutePath(), new ServerViewableLevels(event.getServer())).ifPresent(started -> {
                started.stopWhenProcessExits();
                endpoint.set(started);
            });
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            CompanionEndpoint stopping = endpoint.getAndSet(null);
            if (stopping != null) stopping.stop();
        });
    }
}
