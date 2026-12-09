package lt.tsx.hlr.companion;

import lt.tsx.hlr.companion.http.CompanionEndpoint;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;

@Mod(value = CompanionMod.MOD_ID, dist = Dist.CLIENT)
public final class CompanionClient {
    public CompanionClient(IEventBus modEvents) {
        JoinedServerLevels levels = JoinedServerLevels.followJoinedServer();
        modEvents.addListener(FMLClientSetupEvent.class, event ->
            CompanionEndpoint.startFromConfig(FMLPaths.GAMEDIR.get().toAbsolutePath(), levels).ifPresent(CompanionEndpoint::stopWhenProcessExits));
    }
}
