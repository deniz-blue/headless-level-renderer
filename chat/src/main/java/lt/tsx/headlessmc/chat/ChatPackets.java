package lt.tsx.headlessmc.chat;

import java.time.Instant;
import java.util.BitSet;
import java.util.Optional;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;

public final class ChatPackets {
    private ChatPackets() {
    }

    public static ServerboundChatPacket chat(String text) {
        return new ServerboundChatPacket(text, Instant.now(), 0L, null, new LastSeenMessages.Update(0, new BitSet()));
    }

    public static ServerboundChatCommandPacket command(String text) {
        return new ServerboundChatCommandPacket(text.startsWith("/") ? text.substring(1) : text);
    }

    public static Optional<ChatReceived> received(Packet<?> packet) {
        return switch (packet) {
            case ClientboundPlayerChatPacket chat -> Optional.of(new ChatReceived(
                chat.unsignedContent() != null ? chat.unsignedContent().getString() : chat.body().content(), Optional.of(chat.sender())
            ));
            case ClientboundDisguisedChatPacket disguised -> Optional.of(new ChatReceived(disguised.message().getString(), Optional.empty()));
            case ClientboundSystemChatPacket system when !system.overlay() -> Optional.of(new ChatReceived(system.content().getString(), Optional.empty()));
            default -> Optional.empty();
        };
    }
}
