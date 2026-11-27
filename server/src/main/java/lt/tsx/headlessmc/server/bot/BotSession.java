package lt.tsx.headlessmc.server.bot;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class BotSession extends HandledSession {
    private final BotChannel channel;
    private final UUID id;

    BotSession(BotChannel channel, HandlerRegistry handlers) {
        super(channel.name(), handlers, channel.server(), channel.server()::isSameThread, unwraps(channel));
        this.channel = channel;
        this.id = UUIDUtil.createOfflinePlayerUUID(channel.name());
    }

    private static Map<Class<?>, Supplier<?>> unwraps(BotChannel channel) {
        MinecraftServer server = channel.server();
        UUID id = UUIDUtil.createOfflinePlayerUUID(channel.name());
        Supplier<ServerPlayer> player = () -> server.getPlayerList().getPlayer(id);
        return Map.of(
            ServerPlayer.class, player,
            Player.class, player,
            ServerLevel.class, () -> Optional.ofNullable(player.get()).map(ServerPlayer::serverLevel).orElse(null),
            Connection.class, channel::connection,
            RegistryAccess.class, server::registryAccess,
            MinecraftServer.class, () -> server
        );
    }

    public UUID id() {
        return id;
    }

    public ServerPlayer player() {
        ServerPlayer player = channel.server().getPlayerList().getPlayer(id);
        if (player == null) throw new IllegalStateException(name() + " is not in the player list");
        return player;
    }

    boolean awaitingTeleportConfirmation() {
        return player().connection.awaitingPositionFromClient != null;
    }

    void disconnect() {
        close();
        channel.connection().disconnect(Component.literal("bot removed"));
    }

    BotChannel channel() {
        return channel;
    }
}
