package blue.deniz.botplayers;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class BotPlayers {
    private static final long LOGIN_TIMEOUT_SECONDS = 10;
    private static final int MAX_NAME_LENGTH = 16;
    private static final Map<String, BotPlayer> BY_NAME = new ConcurrentHashMap<>();
    private static final Map<UUID, BotPlayer> BY_ID = new ConcurrentHashMap<>();
    private static final Map<BotPlayer, CompletableFuture<BotPlayer>> AWAITING_TELEPORT = new ConcurrentHashMap<>();

    private BotPlayers() {
    }

    public static CompletableFuture<BotPlayer> spawn(MinecraftServer server, String name, Vec3 position) {
        if (!server.isSameThread()) return server.submit(() -> spawn(server, name, position)).thenCompose(future -> future);
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) return CompletableFuture.failedFuture(new IllegalArgumentException("a bot name has 1 to " + MAX_NAME_LENGTH + " characters: " + name));
        if (BY_NAME.containsKey(name)) return CompletableFuture.failedFuture(new IllegalArgumentException("there is already a bot named " + name));
        BotChannel channel = BotLogin.start(server, name);
        BotPlayer bot = new BotPlayer(channel);
        BY_NAME.put(name, bot);
        BY_ID.put(bot.id(), bot);
        CompletableFuture<BotPlayer> spawned = new CompletableFuture<>();
        channel.loggedIn().whenComplete((ignored, failure) -> server.execute(() -> finishSpawn(bot, position, failure, spawned)));
        CompletableFuture.delayedExecutor(LOGIN_TIMEOUT_SECONDS, TimeUnit.SECONDS).execute(() -> server.execute(() -> failStalledSpawn(bot, spawned)));
        return spawned;
    }

    public static Optional<BotPlayer> find(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }

    public static Collection<BotPlayer> all() {
        return List.copyOf(BY_NAME.values());
    }

    public static void remove(BotPlayer bot) {
        BY_NAME.remove(bot.name(), bot);
        BY_ID.remove(bot.id(), bot);
        bot.disconnect();
    }

    static Optional<BotPlayer> find(ServerPlayer player) {
        return Optional.ofNullable(BY_ID.get(player.getUUID()));
    }

    static void tickConnections() {
        for (BotPlayer bot : BY_NAME.values()) {
            bot.channel().connection().tick();
            if (!bot.channel().connection().isConnected()) remove(bot);
        }
        AWAITING_TELEPORT.entrySet().removeIf(entry -> completeWhenTeleportConfirmed(entry.getKey(), entry.getValue()));
    }

    private static boolean completeWhenTeleportConfirmed(BotPlayer bot, CompletableFuture<BotPlayer> spawned) {
        if (spawned.isDone() || !BY_NAME.containsValue(bot)) return true;
        if (bot.awaitingTeleportConfirmation()) return false;
        spawned.complete(bot);
        return true;
    }

    static void removeAll() {
        all().forEach(BotPlayers::remove);
    }

    private static void finishSpawn(BotPlayer bot, Vec3 position, Throwable failure, CompletableFuture<BotPlayer> spawned) {
        if (failure != null) {
            remove(bot);
            spawned.completeExceptionally(failure);
            return;
        }
        ServerPlayer player = bot.player();
        player.teleportTo(player.serverLevel(), position.x, position.y, position.z, 0.0F, 0.0F);
        AWAITING_TELEPORT.put(bot, spawned);
    }

    private static void failStalledSpawn(BotPlayer bot, CompletableFuture<BotPlayer> spawned) {
        if (spawned.isDone()) return;
        AWAITING_TELEPORT.remove(bot);
        String stall = LoginStall.describe(bot.channel(), LOGIN_TIMEOUT_SECONDS);
        remove(bot);
        spawned.completeExceptionally(new IllegalStateException(stall));
    }
}
