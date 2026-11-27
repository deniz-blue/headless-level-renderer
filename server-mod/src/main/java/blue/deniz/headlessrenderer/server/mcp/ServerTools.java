package blue.deniz.headlessrenderer.server.mcp;

import static blue.deniz.headlessrenderer.server.mcp.InputSchema.bool;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.integer;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.oneOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.string;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;

final class ServerTools {
    private static final int MAX_STEP_TICKS = 72_000;
    private static final int MAX_LOG_LINES = 1000;

    private ServerTools() {
    }

    static List<McpTool> tools(ToolContext context) {
        return List.of(
            new McpTool("run_console_command", "Run a command as the server console (permission level 4), for setup such as /give, /setblock, /gamemode. Returns the command's output lines and whether it succeeded.",
                InputSchema.object().required("command", string("command, with or without the slash")).build(),
                arguments -> context.onServerThread(() -> ToolResult.json(ConsoleCommands.run(context.server(), arguments.string("command"))))),
            new McpTool("control_time", "Freeze, unfreeze, step or sprint the game (vanilla /tick). step returns once the ticks have run; sprint returns once the sprint has finished. "
                + "Answers the world's game time, which advances only in ticks that run (the server's own tick count, as in events, also counts frozen ticks). "
                + "Unlike vanilla, where players keep moving under /tick freeze, bots stop moving while frozen and move only in stepped ticks.",
                InputSchema.object().required("action", oneOf("what to do", List.of("freeze", "unfreeze", "step", "sprint")))
                    .optional("ticks", integer("ticks for step or sprint", 1, MAX_STEP_TICKS)).build(),
                arguments -> controlTime(context, arguments)),
            new McpTool("read_tick_times", "The numbers of /tick query: tick rate, whether frozen or sprinting, average tick time and the median, 95th and 99th percentile of the last 100 ticks, in ms.",
                InputSchema.object().build(), arguments -> context.onServerThread(() -> ToolResult.json(tickTimes(context.server())))),
            new McpTool("read_server_log", "Server log lines (with stack traces of exceptions) after a cursor. Pass the returned next as since to continue; dropped counts lines lost from the ring of 4096.",
                InputSchema.object().required("since", integer("cursor, 0 for the oldest kept line", 0, Integer.MAX_VALUE))
                    .optional("limit", integer("most lines, default 100", 1, MAX_LOG_LINES))
                    .optional("exceptions_only", bool("only lines that carry an exception")).build(),
                arguments -> CompletableFuture.completedFuture(ToolResult.json(context.log().read(
                    arguments.integer("since", 0, Integer.MAX_VALUE), arguments.optionalInteger("limit", 1, MAX_LOG_LINES).orElse(100),
                    arguments.optionalBoolean("exceptions_only").orElse(false)))))
        );
    }

    private static CompletableFuture<ToolResult> controlTime(ToolContext context, ToolArguments arguments) {
        String action = arguments.string("action");
        return context.onServerThread(() -> startTimeControl(context, action, arguments)).thenCompose(wait -> wait)
            .thenCompose(ignored -> context.onServerThread(() -> ToolResult.json(Map.of("action", action, "gameTime", context.server().overworld().getGameTime()))));
    }

    private static CompletableFuture<Void> startTimeControl(ToolContext context, String action, ToolArguments arguments) {
        ServerTickRateManager rate = context.server().tickRateManager();
        switch (action) {
            case "freeze" -> rate.setFrozen(true);
            case "unfreeze" -> rate.setFrozen(false);
            case "step" -> {
                if (!rate.stepGameIfPaused(arguments.integer("ticks", 1, MAX_STEP_TICKS))) throw new ToolFailure("the game is not frozen; freeze it first");
                return context.tickWaits().untilTickEnd(1, () -> !rate.isSteppingForward());
            }
            case "sprint" -> {
                rate.requestGameToSprint(arguments.integer("ticks", 1, MAX_STEP_TICKS));
                return context.tickWaits().untilTickEnd(1, () -> !rate.isSprinting());
            }
            default -> throw new ToolFailure("unknown action " + action + "; actions are freeze, unfreeze, step, sprint");
        }
        return CompletableFuture.completedFuture(null);
    }

    private static Map<String, Object> tickTimes(MinecraftServer server) {
        long[] sorted = Arrays.copyOf(server.getTickTimesNanos(), server.getTickTimesNanos().length);
        Arrays.sort(sorted);
        Map<String, Object> times = new LinkedHashMap<>();
        times.put("tickRate", server.tickRateManager().tickrate());
        times.put("frozen", server.tickRateManager().isFrozen());
        times.put("sprinting", server.tickRateManager().isSprinting());
        times.put("averageMs", server.getAverageTickTimeNanos() / 1.0E6);
        times.put("targetMs", server.tickRateManager().nanosecondsPerTick() / 1.0E6);
        times.put("p50Ms", sorted[sorted.length / 2] / 1.0E6);
        times.put("p95Ms", sorted[(int) (sorted.length * 0.95)] / 1.0E6);
        times.put("p99Ms", sorted[(int) (sorted.length * 0.99)] / 1.0E6);
        return times;
    }
}
