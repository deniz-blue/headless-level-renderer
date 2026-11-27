package lt.tsx.headlessmc.server.bot;

import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomReportDetailsPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundServerLinksPacket;
import net.minecraft.network.protocol.common.ClientboundStoreCookiePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.configuration.ClientboundResetChatPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ClientboundUpdateEnabledFeaturesPacket;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;

abstract class RecordingConfigurationListener implements ClientConfigurationPacketListener {
    protected final BotChannel channel;

    RecordingConfigurationListener(BotChannel channel) {
        this.channel = channel;
    }

    @Override
    public void handleKeepAlive(ClientboundKeepAlivePacket packet) {
        channel.handle(packet);
    }

    @Override
    public void handlePing(ClientboundPingPacket packet) {
        channel.handle(packet);
    }

    @Override
    public void handleSelectKnownPacks(ClientboundSelectKnownPacks packet) {
        channel.handle(packet);
    }

    @Override
    public void handleResourcePackPush(ClientboundResourcePackPushPacket packet) {
        channel.handle(packet);
    }

    @Override
    public void handleRequestCookie(ClientboundCookieRequestPacket packet) {
        channel.handle(packet);
    }

    @Override
    public void handleDisconnect(ClientboundDisconnectPacket packet) {
        channel.noteReceived(packet);
        channel.connection().disconnect(packet.reason());
    }

    @Override
    public void handleResourcePackPop(ClientboundResourcePackPopPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleUpdateTags(ClientboundUpdateTagsPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleStoreCookie(ClientboundStoreCookiePacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleTransfer(ClientboundTransferPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleServerLinks(ClientboundServerLinksPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleRegistryData(ClientboundRegistryDataPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleEnabledFeatures(ClientboundUpdateEnabledFeaturesPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public void handleResetChat(ClientboundResetChatPacket packet) {
        channel.noteReceived(packet);
    }

    @Override
    public Connection getConnection() {
        return channel.connection();
    }

    @Override
    public ReentrantBlockableEventLoop<?> getMainThreadEventLoop() {
        return channel.server();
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
        return ConnectionProtocol.CONFIGURATION;
    }
}
