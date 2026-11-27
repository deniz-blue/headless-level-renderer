package lt.tsx.headlessmc.server;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import lt.tsx.headlessmc.mcp.InputSchema;
import lt.tsx.headlessmc.mcp.McpTool;
import lt.tsx.headlessmc.mcp.ToolFailure;
import lt.tsx.headlessmc.mcp.ToolResult;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

final class ServerTools {
    private static final double MAX_COORDINATE = 30_000_000;

    private ServerTools() {
    }

    static List<McpTool> tools(MinecraftServer server) {
        return List.of(
            new McpTool("spawn_bot", "Log a bot player in over an in-memory connection and teleport it. Returns once it has confirmed the teleport. The bot is a session named after it.",
                InputSchema.object().required("name", InputSchema.string("player name, 1 to 16 characters"))
                    .optional("x", InputSchema.number("default: world spawn")).optional("y", InputSchema.number("default: world spawn"))
                    .optional("z", InputSchema.number("default: world spawn")).build(),
                arguments -> onServerThread(server, () -> {
                    Vec3 spawn = Vec3.atBottomCenterOf(server.overworld().getSharedSpawnPos());
                    return new Vec3(coordinate(arguments.optionalNumber("x").orElse(spawn.x)), coordinate(arguments.optionalNumber("y").orElse(spawn.y)),
                        coordinate(arguments.optionalNumber("z").orElse(spawn.z)));
                }).thenCompose(position -> ServerSessions.spawnBot(server, arguments.string("name"), position))
                    .thenApply(bot -> ToolResult.text("spawned " + bot.name()))),
            new McpTool("remove_bot", "Disconnect a bot and close its session.",
                InputSchema.object().required("name", InputSchema.string("bot name")).build(),
                arguments -> onServerThread(server, () -> {
                    Bots.remove(Bots.find(arguments.string("name")).orElseThrow(() -> new ToolFailure("no bot named " + arguments.string("name"))));
                    return ToolResult.text("removed " + arguments.string("name"));
                })),
            new McpTool("run_console_command", "Run a command as the server console (permission level 4), for setup such as /give, /setblock, /gamemode. Returns the command's output lines and whether it succeeded.",
                InputSchema.object().required("command", InputSchema.string("command, with or without the slash")).build(),
                arguments -> onServerThread(server, () -> ToolResult.json(ConsoleCommands.run(server, arguments.string("command")))))
        );
    }

    private static double coordinate(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > MAX_COORDINATE) throw new ToolFailure("coordinates must be finite and within 30 million");
        return value;
    }

    private static <T> CompletableFuture<T> onServerThread(MinecraftServer server, Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, server);
    }
}
