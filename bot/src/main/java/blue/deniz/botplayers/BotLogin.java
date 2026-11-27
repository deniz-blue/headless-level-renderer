package blue.deniz.botplayers;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;

final class BotLogin {
    private static final int EVENT_CAPACITY = 8192;

    private BotLogin() {
    }

    static BotChannel start(MinecraftServer server, String name) {
        Connection connection = Connection.connectToLocalServer(MemoryChannels.addressOf(server));
        BotChannel channel = new BotChannel(server, name, connection, new BotEventRing(EVENT_CAPACITY));
        connection.initiateServerboundPlayConnection("localhost", 0, new LoginPhaseListener(channel));
        connection.send(new ServerboundHelloPacket(name, UUIDUtil.createOfflinePlayerUUID(name)));
        return channel;
    }
}
