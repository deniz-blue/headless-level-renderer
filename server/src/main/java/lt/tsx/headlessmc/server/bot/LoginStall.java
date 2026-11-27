package lt.tsx.headlessmc.server.bot;

import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerConnectionListener;

final class LoginStall {
    private LoginStall() {
    }

    static String describe(BotChannel channel, long timeoutSeconds) {
        String clientPhase = channel.connection().getPacketListener() == null
            ? "before login"
            : channel.connection().getPacketListener().protocol().id() + " phase";
        return "%s: login did not finish within %d s, client in %s, last packet from the server %s, server waiting on configuration task %s".formatted(
            channel.name(), timeoutSeconds, clientPhase, channel.lastClientboundPacketType(), waitingConfigurationTask(channel)
        );
    }

    private static String waitingConfigurationTask(BotChannel channel) {
        ServerConnectionListener listener = channel.server().getConnection();
        synchronized (listener.connections) {
            for (Connection connection : listener.connections) {
                PacketListener packetListener = connection.getPacketListener();
                if (packetListener instanceof ServerConfigurationPacketListenerImpl configuration
                    && configuration.getOwner().getName().equals(channel.name())) {
                    return configuration.currentTask == null ? "none" : configuration.currentTask.type().id();
                }
            }
        }
        return "none (not in the configuration phase)";
    }
}
