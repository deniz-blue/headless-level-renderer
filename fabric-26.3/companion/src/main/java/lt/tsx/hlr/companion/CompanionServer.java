package lt.tsx.hlr.companion;

import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.hlr.companion.http.CompanionEndpoint;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class CompanionServer implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        AtomicReference<CompanionEndpoint> endpoint = new AtomicReference<>();
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            CompanionEndpoint.startFromConfig(server.getServerDirectory().toAbsolutePath(), new ServerViewableLevels(server)).ifPresent(started -> {
                started.stopWhenProcessExits();
                endpoint.set(started);
            }));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            CompanionEndpoint stopping = endpoint.getAndSet(null);
            if (stopping != null) stopping.stop();
        });
    }
}
