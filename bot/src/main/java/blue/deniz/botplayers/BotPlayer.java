package blue.deniz.botplayers;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.server.level.ServerPlayer;

public final class BotPlayer {
    private final BotChannel channel;
    private final UUID id;
    private final BotActions actions;
    private volatile MovementInput movement = MovementInput.STANDING;

    BotPlayer(BotChannel channel) {
        this.channel = channel;
        this.id = UUIDUtil.createOfflinePlayerUUID(channel.name());
        this.actions = new BotActions(this);
    }

    public String name() {
        return channel.name();
    }

    public UUID id() {
        return id;
    }

    public ServerPlayer player() {
        ServerPlayer player = channel.server().getPlayerList().getPlayer(id);
        if (player == null) throw new IllegalStateException(name() + " is not in the player list");
        return player;
    }

    public BotActions actions() {
        return actions;
    }

    public MovementInput movement() {
        return movement;
    }

    public void setMovement(MovementInput next) {
        channel.requireServerThread();
        MovementInput previous = movement;
        movement = next;
        MovementPackets.between(previous, next, player()).forEach(this::send);
    }

    public PlayerState state(Set<PlayerStateField> fields) {
        channel.requireServerThread();
        return PlayerStateReader.read(player(), fields);
    }

    public BotEventPage events(long since, int limit) {
        return channel.events().read(since, limit);
    }

    public void send(Packet<ServerGamePacketListener> packet) {
        channel.connection().send(packet);
    }

    boolean awaitingTeleportConfirmation() {
        return player().connection.awaitingPositionFromClient != null;
    }

    void disconnect() {
        channel.connection().disconnect(Component.literal("bot removed"));
    }

    BotChannel channel() {
        return channel;
    }
}
