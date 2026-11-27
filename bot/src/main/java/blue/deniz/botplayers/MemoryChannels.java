package blue.deniz.botplayers;

import java.net.SocketAddress;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;

final class MemoryChannels {
    private static final Map<MinecraftServer, SocketAddress> ADDRESSES = new WeakHashMap<>();

    private MemoryChannels() {
    }

    static synchronized SocketAddress addressOf(MinecraftServer server) {
        return ADDRESSES.computeIfAbsent(server, key -> key.getConnection().startMemoryChannel());
    }
}
