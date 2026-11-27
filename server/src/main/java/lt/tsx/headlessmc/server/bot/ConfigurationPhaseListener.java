package lt.tsx.headlessmc.server.bot;

import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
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
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.configuration.ClientboundResetChatPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ClientboundUpdateEnabledFeaturesPacket;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.payload.CommonRegisterPayload;
import net.neoforged.neoforge.network.payload.CommonVersionPayload;
import net.neoforged.neoforge.network.payload.ConfigFilePayload;
import net.neoforged.neoforge.network.payload.MinecraftRegisterPayload;
import net.neoforged.neoforge.network.payload.MinecraftUnregisterPayload;
import net.neoforged.neoforge.network.payload.ModdedNetworkPayload;
import net.neoforged.neoforge.network.payload.ModdedNetworkQueryPayload;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

final class ConfigurationPhaseListener implements ClientConfigurationPacketListener {
    private final BotChannel channel;
    private volatile ConnectionType connectionType = ConnectionType.OTHER;

    ConfigurationPhaseListener(BotChannel channel) {
        this.channel = channel;
    }

    @Override
    public void handleCustomPayload(ClientboundCustomPayloadPacket packet) {
        switch (packet.payload()) {
            case ModdedNetworkQueryPayload query -> answerNetworkQuery();
            case ModdedNetworkPayload negotiated -> NetworkRegistry.initializeNeoForgeConnection(this, negotiated.setup());
            case MinecraftRegisterPayload register -> NetworkRegistry.onMinecraftRegister(getConnection(), register.newChannels());
            case MinecraftUnregisterPayload unregister -> NetworkRegistry.onMinecraftUnregister(getConnection(), unregister.forgottenChannels());
            case CommonVersionPayload version -> NetworkRegistry.checkCommonVersion(this, version);
            case CommonRegisterPayload register -> NetworkRegistry.onCommonRegister(this, register);
            // NeoForge's client handler for this payload calls Minecraft.getInstance(), which is null in a server JVM.
            case ConfigFilePayload configFile -> { }
            default -> handleOtherPayload(packet);
        }
    }

    private void answerNetworkQuery() {
        connectionType = ConnectionType.NEOFORGE;
        NetworkRegistry.onNetworkQuery(this);
    }

    private void handleOtherPayload(ClientboundCustomPayloadPacket packet) {
        if (NetworkRegistry.isModdedPayload(packet.payload())) {
            NetworkRegistry.handleModdedPayload(this, packet);
        }
    }

    @Override
    public void handleConfigurationFinished(ClientboundFinishConfigurationPacket packet) {
        NetworkRegistry.onConfigurationFinished(this);
        Connection connection = channel.connection();
        var decorator = RegistryFriendlyByteBuf.decorator(channel.server().registryAccess(), connectionType);
        connection.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(decorator), PlayPhaseListener.create(channel, connectionType));
        channel.reply(packet);
        connection.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(decorator));
    }

    @Override
    public void send(Packet<?> packet) {
        NetworkRegistry.checkPacket(packet, this);
        channel.connection().send(packet);
    }

    @Override
    public ConnectionType getConnectionType() {
        return connectionType;
    }

    @Override
    public void handleKeepAlive(ClientboundKeepAlivePacket packet) {
        channel.reply(packet);
    }

    @Override
    public void handlePing(ClientboundPingPacket packet) {
        channel.reply(packet);
    }

    @Override
    public void handleSelectKnownPacks(ClientboundSelectKnownPacks packet) {
        channel.reply(packet);
    }

    @Override
    public void handleResourcePackPush(ClientboundResourcePackPushPacket packet) {
        channel.reply(packet);
    }

    @Override
    public void handleRequestCookie(ClientboundCookieRequestPacket packet) {
        channel.reply(packet);
    }

    @Override
    public void handleDisconnect(ClientboundDisconnectPacket packet) {
        channel.connection().disconnect(packet.reason());
    }

    @Override
    public void handleResourcePackPop(ClientboundResourcePackPopPacket packet) {
    }

    @Override
    public void handleUpdateTags(ClientboundUpdateTagsPacket packet) {
    }

    @Override
    public void handleStoreCookie(ClientboundStoreCookiePacket packet) {
    }

    @Override
    public void handleTransfer(ClientboundTransferPacket packet) {
    }

    @Override
    public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket packet) {
    }

    @Override
    public void handleServerLinks(ClientboundServerLinksPacket packet) {
    }

    @Override
    public void handleRegistryData(ClientboundRegistryDataPacket packet) {
    }

    @Override
    public void handleEnabledFeatures(ClientboundUpdateEnabledFeaturesPacket packet) {
    }

    @Override
    public void handleResetChat(ClientboundResetChatPacket packet) {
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
