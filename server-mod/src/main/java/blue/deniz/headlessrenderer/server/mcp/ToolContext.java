package blue.deniz.headlessrenderer.server.mcp;

import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.BotPlayers;
import blue.deniz.headlessrenderer.server.LevelPictureQueue;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;

record ToolContext(MinecraftServer server, LevelPictureQueue pictures, TickWaits tickWaits, ServerLogRing log) {
    <T> CompletableFuture<T> onServerThread(Supplier<T> read) {
        return CompletableFuture.supplyAsync(read, server);
    }

    CompletableFuture<Void> untilTickEnd(int minimumTickEnds, BooleanSupplier finished) {
        return onServerThread(() -> tickWaits.untilTickEnd(minimumTickEnds, finished)).thenCompose(wait -> wait);
    }

    static BotPlayer bot(String name) {
        return BotPlayers.find(name).orElseThrow(() -> new ToolFailure("no bot named " + name));
    }
}
