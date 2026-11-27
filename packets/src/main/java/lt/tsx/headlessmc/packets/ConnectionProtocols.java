package lt.tsx.headlessmc.packets;

import io.netty.channel.ChannelHandler;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.ProtocolInfo;

public final class ConnectionProtocols {
    private ConnectionProtocols() {
    }

    public static ProtocolInfo<?> sending(Connection connection) {
        ChannelHandler encoder = connection.channel().pipeline().get("encoder");
        if (encoder instanceof PacketEncoder<?> packetEncoder) return packetEncoder.getProtocolInfo();
        throw new IllegalStateException("connection has no packet encoder yet");
    }
}
