package lt.tsx.headlessmc.server.bot;

import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.payload.CommonRegisterPayload;
import net.neoforged.neoforge.network.payload.CommonVersionPayload;
import net.neoforged.neoforge.network.payload.ConfigFilePayload;
import net.neoforged.neoforge.network.payload.MinecraftRegisterPayload;
import net.neoforged.neoforge.network.payload.MinecraftUnregisterPayload;
import net.neoforged.neoforge.network.payload.ModdedNetworkPayload;
import net.neoforged.neoforge.network.payload.ModdedNetworkQueryPayload;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

final class ConfigurationPhaseListener extends RecordingConfigurationListener {
    private volatile ConnectionType connectionType = ConnectionType.OTHER;

    ConfigurationPhaseListener(BotChannel channel) {
        super(channel);
    }

    @Override
    public void handleCustomPayload(ClientboundCustomPayloadPacket packet) {
        channel.noteReceived(packet);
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
        channel.noteReceived(packet);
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
}
