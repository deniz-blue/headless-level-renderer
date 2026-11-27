package lt.tsx.headlessmc.server.bot;

import com.mojang.logging.LogUtils;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;

final class PlayPhaseListener implements InvocationHandler {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final BotChannel channel;
    private final ConnectionType connectionType;

    private PlayPhaseListener(BotChannel channel, ConnectionType connectionType) {
        this.channel = channel;
        this.connectionType = connectionType;
    }

    static ClientGamePacketListener create(BotChannel channel, ConnectionType connectionType) {
        return (ClientGamePacketListener) Proxy.newProxyInstance(
            ClientGamePacketListener.class.getClassLoader(), new Class<?>[] {ClientGamePacketListener.class}, new PlayPhaseListener(channel, connectionType)
        );
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        return switch (method.getName()) {
            case "flow" -> PacketFlow.CLIENTBOUND;
            case "protocol" -> ConnectionProtocol.PLAY;
            case "isAcceptingMessages" -> channel.connection().isConnected();
            case "getConnection" -> channel.connection();
            case "getConnectionType" -> connectionType;
            case "getMainThreadEventLoop" -> channel.server();
            case "onDisconnect" -> disconnected((DisconnectionDetails) args[0]);
            case "onPacketError" -> packetFailed((Packet<?>) args[0], (Exception) args[1]);
            default -> handlePacketOrDefault(proxy, method, args);
        };
    }

    private Object handlePacketOrDefault(Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getName().equals("send") && args[0] instanceof Packet<?> packet) return send(packet);
        if (method.getName().startsWith("handle") && args[0] instanceof Packet<?> packet) return handle(packet);
        if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
        throw new UnsupportedOperationException(method.toGenericString());
    }

    private Object handle(Packet<?> packet) {
        if (packet instanceof BundlePacket<?> bundle) {
            bundle.subPackets().forEach(this::handle);
            return null;
        }
        channel.noteReceived(packet);
        channel.reply(packet);
        if (packet instanceof ClientboundLoginPacket) channel.markLoggedIn();
        if (packet instanceof ClientboundDisconnectPacket disconnect) channel.connection().disconnect(disconnect.reason());
        return null;
    }

    private Object send(Packet<?> packet) {
        channel.connection().send(packet);
        return null;
    }

    private Object disconnected(DisconnectionDetails details) {
        channel.markDisconnected(details.reason());
        return null;
    }

    private Object packetFailed(Packet<?> packet, Exception failure) {
        LOGGER.error("{} failed to handle {}", channel.name(), packet.type().id(), failure);
        return null;
    }
}
