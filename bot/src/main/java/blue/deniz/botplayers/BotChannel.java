package blue.deniz.botplayers;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;

final class BotChannel {
    private final MinecraftServer server;
    private final String name;
    private final Connection connection;
    private final BotEventRing events;
    private final CompletableFuture<Void> loggedIn = new CompletableFuture<>();
    private volatile String lastClientboundPacketType = "none";

    BotChannel(MinecraftServer server, String name, Connection connection, BotEventRing events) {
        this.server = server;
        this.name = name;
        this.connection = connection;
        this.events = events;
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

    BotEventRing events() {
        return events;
    }

    CompletableFuture<Void> loggedIn() {
        return loggedIn;
    }

    String lastClientboundPacketType() {
        return lastClientboundPacketType;
    }

    void requireServerThread() {
        if (!server.isSameThread()) throw new IllegalStateException(name + " is read and driven on the server thread");
    }

    void record(Packet<?> packet) {
        BotEvent event = PacketEvents.toEvent(packet, server.getTickCount());
        lastClientboundPacketType = event.type();
        events.add(event);
    }

    void reply(Packet<?> clientbound) {
        RequiredReplies.replyTo(clientbound).ifPresent(connection::send);
    }

    void handle(Packet<?> clientbound) {
        record(clientbound);
        reply(clientbound);
    }

    void markLoggedIn() {
        loggedIn.complete(null);
    }

    void markDisconnected(Component reason) {
        events.add(new BotEvent(server.getTickCount(), "disconnected", Map.of("reason", reason.getString())));
        loggedIn.completeExceptionally(new IllegalStateException(name + " was disconnected during login: " + reason.getString()));
    }
}
