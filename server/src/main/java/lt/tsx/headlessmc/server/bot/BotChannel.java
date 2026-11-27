package lt.tsx.headlessmc.server.bot;

import java.util.concurrent.CompletableFuture;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;

final class BotChannel {
    private final MinecraftServer server;
    private final String name;
    private final Connection connection;
    private final CompletableFuture<Void> loggedIn = new CompletableFuture<>();
    private volatile String lastClientboundPacketType = "none";

    BotChannel(MinecraftServer server, String name, Connection connection) {
        this.server = server;
        this.name = name;
        this.connection = connection;
    }

    MinecraftServer server() {
        return server;
    }

    String name() {
        return name;
    }

    Connection connection() {
        return connection;
    }

    CompletableFuture<Void> loggedIn() {
        return loggedIn;
    }

    String lastClientboundPacketType() {
        return lastClientboundPacketType;
    }

    void noteReceived(Packet<?> packet) {
        lastClientboundPacketType = packet.type().id().getPath();
    }

    void reply(Packet<?> clientbound) {
        RequiredReplies.replyTo(clientbound).ifPresent(connection::send);
    }

    void handle(Packet<?> clientbound) {
        noteReceived(clientbound);
        reply(clientbound);
    }

    void markLoggedIn() {
        loggedIn.complete(null);
    }

    void markDisconnected(Component reason) {
        loggedIn.completeExceptionally(new IllegalStateException(name + " was disconnected during login: " + reason.getString()));
    }
}
