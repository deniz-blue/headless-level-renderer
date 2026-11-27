package lt.tsx.headlessmc.server.bot;

import java.net.SocketAddress;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class Bots {
    private static final long LOGIN_TIMEOUT_SECONDS = 10;
    private static final int MAX_NAME_LENGTH = 16;
    private static final Map<String, BotSession> BY_NAME = new ConcurrentHashMap<>();
    private static final Map<BotSession, CompletableFuture<BotSession>> AWAITING_TELEPORT = new ConcurrentHashMap<>();
    private static SocketAddress memoryChannel;

    private Bots() {
    }

    public static CompletableFuture<BotSession> spawn(MinecraftServer server, String name, Vec3 position, HandlerRegistry handlers) {
        if (!server.isSameThread()) return server.submit(() -> spawn(server, name, position, handlers)).thenCompose(future -> future);
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) return CompletableFuture.failedFuture(new IllegalArgumentException("a bot name has 1 to " + MAX_NAME_LENGTH + " characters: " + name));
        if (BY_NAME.containsKey(name)) return CompletableFuture.failedFuture(new IllegalArgumentException("there is already a bot named " + name));
        if (memoryChannel == null) memoryChannel = server.getConnection().startMemoryChannel();
        Connection connection = Connection.connectToLocalServer(memoryChannel);
        BotChannel channel = new BotChannel(server, name, connection);
        connection.initiateServerboundPlayConnection("localhost", 0, new LoginPhaseListener(channel));
        connection.send(new ServerboundHelloPacket(name, UUIDUtil.createOfflinePlayerUUID(name)));
        BotSession bot = new BotSession(channel, handlers);
        BY_NAME.put(name, bot);
        CompletableFuture<BotSession> spawned = new CompletableFuture<>();
        channel.loggedIn().whenComplete((ignored, failure) -> server.execute(() -> finishSpawn(bot, position, failure, spawned)));
        CompletableFuture.delayedExecutor(LOGIN_TIMEOUT_SECONDS, TimeUnit.SECONDS).execute(() -> server.execute(() -> failStalledSpawn(bot, spawned)));
        return spawned;
    }

    public static Optional<BotSession> find(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }

    public static Collection<BotSession> all() {
        return List.copyOf(BY_NAME.values());
    }

    public static void remove(BotSession bot) {
        BY_NAME.remove(bot.name(), bot);
        bot.disconnect();
    }

    public static void removeAll() {
        all().forEach(Bots::remove);
    }

    public static void tickConnections() {
        for (BotSession bot : BY_NAME.values()) {
            bot.channel().connection().tick();
            if (!bot.channel().connection().isConnected()) remove(bot);
        }
        AWAITING_TELEPORT.entrySet().removeIf(entry -> completeWhenTeleportConfirmed(entry.getKey(), entry.getValue()));
    }

    private static boolean completeWhenTeleportConfirmed(BotSession bot, CompletableFuture<BotSession> spawned) {
        if (spawned.isDone() || !BY_NAME.containsValue(bot)) return true;
        if (bot.awaitingTeleportConfirmation()) return false;
        spawned.complete(bot);
        return true;
    }

    private static void finishSpawn(BotSession bot, Vec3 position, Throwable failure, CompletableFuture<BotSession> spawned) {
        if (failure != null) {
            remove(bot);
            spawned.completeExceptionally(failure);
            return;
        }
        ServerPlayer player = bot.player();
        player.teleportTo(player.serverLevel(), position.x, position.y, position.z, 0.0F, 0.0F);
        AWAITING_TELEPORT.put(bot, spawned);
    }

    private static void failStalledSpawn(BotSession bot, CompletableFuture<BotSession> spawned) {
        if (spawned.isDone()) return;
        AWAITING_TELEPORT.remove(bot);
        remove(bot);
        spawned.completeExceptionally(new IllegalStateException(bot.name() + ": login did not finish within " + LOGIN_TIMEOUT_SECONDS + " s"));
    }
}
