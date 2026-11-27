package blue.deniz.botplayers;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(BotPlayersMod.MOD_ID)
public final class BotPlayersMod {
    public static final String MOD_ID = "botplayers";

    public BotPlayersMod() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> BotPlayers.tickConnections());
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> BotPlayers.removeAll());
    }
}
