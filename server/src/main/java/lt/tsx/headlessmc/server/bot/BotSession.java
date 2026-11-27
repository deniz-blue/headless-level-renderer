package lt.tsx.headlessmc.server.bot;

import com.mojang.logging.LogUtils;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import lt.tsx.headlessmc.api.Event;
import lt.tsx.headlessmc.session.HandledSession;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

public final class BotSession extends HandledSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Class<?>> UNWRAP_TYPES = Set.of(ServerPlayer.class, ServerLevel.class, Connection.class, RegistryAccess.class, MinecraftServer.class);
    private final BotChannel channel;
    private final UUID id;

    BotSession(BotChannel channel, HandlerRegistry handlers) {
        super(channel.name(), handlers);
        this.channel = channel;
        this.id = UUIDUtil.createOfflinePlayerUUID(channel.name());
    }

    public UUID id() {
        return id;
    }

    public ServerPlayer player() {
        ServerPlayer player = channel.server().getPlayerList().getPlayer(id);
        if (player == null) throw new IllegalStateException(name() + " is not in the player list");
        return player;
    }

    @Override
    protected Set<Class<?>> unwrapTypes() {
        return UNWRAP_TYPES;
    }

    @Override
    protected Executor gameThread() {
        return channel.server();
    }

    @Override
    protected boolean onGameThread() {
        return channel.server().isSameThread();
    }

    @Override
    protected void listenerFailed(Event event, Throwable failure) {
        LOGGER.error("{} listener failed on {}", name(), event.getClass().getSimpleName(), failure);
    }

    @Override
    public <T> Optional<T> unwrap(Class<T> type) {
        Object value = null;
        if (type == ServerPlayer.class) value = channel.server().getPlayerList().getPlayer(id);
        else if (type == ServerLevel.class) value = Optional.ofNullable(channel.server().getPlayerList().getPlayer(id)).map(ServerPlayer::serverLevel).orElse(null);
        else if (type == Connection.class) value = channel.connection();
        else if (type == RegistryAccess.class) value = channel.server().registryAccess();
        else if (type == MinecraftServer.class) value = channel.server();
        return Optional.ofNullable(value).map(type::cast);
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
