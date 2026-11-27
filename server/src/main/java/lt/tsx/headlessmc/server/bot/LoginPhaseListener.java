package lt.tsx.headlessmc.server.bot;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundGameProfilePacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;

final class LoginPhaseListener implements ClientLoginPacketListener {
    private static final ClientInformation VIEW_DISTANCE_2 = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 0, HumanoidArm.RIGHT, false, true);
    private final BotChannel channel;

    LoginPhaseListener(BotChannel channel) {
        this.channel = channel;
    }

    @Override
    public void handleHello(ClientboundHelloPacket packet) {
        channel.connection().disconnect(Component.literal("the server asked a bot for encryption"));
    }

    @Override
    public void handleGameProfile(ClientboundGameProfilePacket packet) {
        channel.connection().setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, new ConfigurationPhaseListener(channel));
        channel.connection().send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        channel.connection().setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
        channel.connection().send(new ServerboundCustomPayloadPacket(new BrandPayload("headlessmc")));
        channel.connection().send(new ServerboundClientInformationPacket(VIEW_DISTANCE_2));
    }

    @Override
    public void handleDisconnect(ClientboundLoginDisconnectPacket packet) {
        channel.connection().disconnect(packet.getReason());
    }

    @Override
    public void handleCompression(ClientboundLoginCompressionPacket packet) {
    }

    @Override
    public void handleCustomQuery(ClientboundCustomQueryPacket packet) {
        channel.connection().send(new ServerboundCustomQueryAnswerPacket(packet.transactionId(), null));
    }

    @Override
    public void handleRequestCookie(ClientboundCookieRequestPacket packet) {
        channel.reply(packet);
    }

    @Override
    public void onDisconnect(DisconnectionDetails details) {
        channel.markDisconnected(details.reason());
    }

    @Override
    public boolean isAcceptingMessages() {
        return channel.connection().isConnected();
    }

    @Override
    public PacketFlow flow() {
        return PacketFlow.CLIENTBOUND;
    }

    @Override
    public ConnectionProtocol protocol() {
        return ConnectionProtocol.LOGIN;
    }
}
