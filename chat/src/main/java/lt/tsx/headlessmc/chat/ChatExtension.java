package lt.tsx.headlessmc.chat;

import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.api.Registry;
import lt.tsx.headlessmc.packets.InboundPackets;
import lt.tsx.headlessmc.packets.PacketSending;
import lt.tsx.headlessmc.packets.PacketsExtension;
import net.minecraft.network.Connection;

public final class ChatExtension implements Extension {
    @Override
    public void register(Registry registry) {
        registry.onAction(Chat.class, Connection.class,
            (session, action) -> PacketSending.send(PacketsExtension.connection(session), ChatPackets.chat(action.text())));
        registry.onAction(Command.class, Connection.class,
            (session, action) -> PacketSending.send(PacketsExtension.connection(session), ChatPackets.command(action.text())));
        registry.publishes(ChatReceived.class, Connection.class,
            (session, publish) -> InboundPackets.listen(PacketsExtension.connection(session), packet -> ChatPackets.received(packet).ifPresent(publish)));
    }
}
