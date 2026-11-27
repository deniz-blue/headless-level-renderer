package lt.tsx.headlessmc.packets;

import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.api.Registry;
import lt.tsx.headlessmc.api.Session;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;

public final class PacketsExtension implements Extension {
    @Override
    public void register(Registry registry) {
        registry.onAction(SendPacket.class, Connection.class, (session, action) -> {
            Connection connection = connection(session);
            return PacketSending.send(connection, PacketJson.build(ConnectionProtocols.sending(connection), action.name(), action.fields(), registries(session)));
        });
        registry.onAction(SendRawPacket.class, Connection.class, (session, action) -> {
            Connection connection = connection(session);
            return PacketSending.send(connection, PacketJson.decodeBody(ConnectionProtocols.sending(connection), action.name(), action.body()));
        });
        registry.publishes(PacketReceived.class, Connection.class, (session, publish) -> {
            RegistryAccess registries = registries(session);
            return InboundPackets.listen(connection(session), packet ->
                publish.accept(new PacketReceived(packet.type().id().toString(), PacketJson.fields(packet, registries))));
        });
    }

    public static Connection connection(Session session) {
        return session.unwrap(Connection.class).orElseThrow(() -> new IllegalStateException(session.name() + " has no connection"));
    }

    public static RegistryAccess registries(Session session) {
        return session.unwrap(RegistryAccess.class).orElse(RegistryAccess.EMPTY);
    }
}
