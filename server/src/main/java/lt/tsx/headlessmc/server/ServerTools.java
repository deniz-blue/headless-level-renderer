package lt.tsx.headlessmc.server;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import lt.tsx.headlessmc.http.InputSchema;
import lt.tsx.headlessmc.http.RecordJson;
import lt.tsx.headlessmc.http.RequestFailure;
import lt.tsx.headlessmc.http.Response;
import lt.tsx.headlessmc.http.Route;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

final class ServerTools {
    private static final double MAX_COORDINATE = 30_000_000;

    private ServerTools() {
    }

    static List<Route> routes(MinecraftServer server) {
        return List.of(
            Route.post("spawn_bot", "Log a bot player in over an in-memory connection and teleport it. Answers once it has confirmed the teleport. The bot is a session named after it.",
                InputSchema.object().required("name", InputSchema.string("player name, 1 to 16 characters"))
                    .optional("x", InputSchema.number("default: world spawn")).optional("y", InputSchema.number("default: world spawn"))
                    .optional("z", InputSchema.number("default: world spawn")).build(),
                request -> onServerThread(server, () -> {
                    Vec3 spawn = Vec3.atBottomCenterOf(server.overworld().getSharedSpawnPos());
                    return new Vec3(coordinate(request.arguments().optionalNumber("x").orElse(spawn.x)), coordinate(request.arguments().optionalNumber("y").orElse(spawn.y)),
                        coordinate(request.arguments().optionalNumber("z").orElse(spawn.z)));
                }).thenCompose(position -> ServerSessions.spawnBot(server, request.arguments().string("name"), position))
                    .thenApply(bot -> named("spawned", bot.name()))),
            Route.post("remove_bot", "Disconnect a bot and close its session.",
                InputSchema.object().required("name", InputSchema.string("bot name")).build(),
                request -> onServerThread(server, () -> {
                    String name = request.arguments().string("name");
                    Bots.remove(Bots.find(name).orElseThrow(() -> new RequestFailure(404, "no bot named " + name)));
                    return named("removed", name);
                })),
            Route.post("run_console_command", "Run a command as the server console (permission level 4), for setup such as /give, /setblock, /gamemode. Answers the command's output lines and whether it succeeded.",
                InputSchema.object().required("command", InputSchema.string("command, with or without the slash")).build(),
                request -> onServerThread(server, () -> Response.json(RecordJson.toJson(ConsoleCommands.run(server, request.arguments().string("command"))))))
        );
    }

    private static Response named(String key, String name) {
        JsonObject json = new JsonObject();
        json.addProperty(key, name);
        return Response.json(json);
    }

    private static double coordinate(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > MAX_COORDINATE) throw new RequestFailure("coordinates must be finite and within 30 million");
        return value;
    }

    private static <T> CompletableFuture<T> onServerThread(MinecraftServer server, Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, server);
    }
}
