package blue.deniz.headlessrenderer.server.mcp;

import static blue.deniz.headlessrenderer.server.mcp.InputSchema.arrayOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.bool;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.integer;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.number;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.oneOf;
import static blue.deniz.headlessrenderer.server.mcp.InputSchema.string;

import blue.deniz.botplayers.BotEvent;
import blue.deniz.botplayers.BotEventPage;
import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.BotPlayers;
import blue.deniz.botplayers.MovementInput;
import blue.deniz.botplayers.PlayerStateField;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

final class BotTools {
    private static final int MAX_EVENTS = 1000;
    private static final List<String> STATE_FIELDS = Arrays.stream(PlayerStateField.values()).map(field -> field.name().toLowerCase(Locale.ROOT)).toList();

    private BotTools() {
    }

    static List<McpTool> tools(ToolContext context) {
        return List.of(
            new McpTool("spawn_bot", "Log a new bot player in through the server's in-memory connection and place it. Returns once it stands there. Without a position it spawns at the world spawn.",
                InputSchema.object().required("name", string("player name, 1 to 16 characters"))
                    .optional("x", number("block x")).optional("y", number("feet y")).optional("z", number("block z")).build(),
                arguments -> spawn(context, arguments)),
            new McpTool("remove_bot", "Disconnect a bot.", InputSchema.object().required("bot", string("bot name")).build(),
                arguments -> context.onServerThread(() -> {
                    BotPlayers.remove(ToolContext.bot(arguments.string("bot")));
                    return ToolResult.text("removed " + arguments.string("bot"));
                })),
            new McpTool("list_bots", "Names and positions of all bots; a bot still logging in has loggingIn true and no position.", InputSchema.object().build(),
                arguments -> context.onServerThread(() -> ToolResult.json(BotPlayers.all().stream().map(bot -> listed(context, bot)).toList()))),
            new McpTool("set_bot_movement", "Set the movement input a bot holds every tick until changed, like keys held on a client. Fields left out keep their current value. Returns the input now held.",
                movementSchema(), arguments -> context.onServerThread(() -> setMovement(arguments))),
            new McpTool("read_bot_state", "Read named fields of a bot's state as the server has it now. Ask only for the fields you need: inventory and nearby_entities are the large ones.",
                InputSchema.object().required("bot", string("bot name")).required("fields", arrayOf("fields to read", oneOf("field", STATE_FIELDS))).build(),
                arguments -> context.onServerThread(() -> readState(arguments))),
            new McpTool("read_bot_events", "Read the events a bot received (one per packet from the server) after a cursor. Pass the returned next as since to continue. dropped counts events lost because the bot's ring of 8192 overflowed.",
                InputSchema.object().required("bot", string("bot name")).required("since", integer("cursor, 0 for the oldest kept event", 0, Integer.MAX_VALUE))
                    .optional("limit", integer("most events to read, default 100", 1, MAX_EVENTS))
                    .optional("types", arrayOf("keep only these event types, for example player_chat, system_chat, block_update, container_set_content, set_health", string("event type"))).build(),
                arguments -> CompletableFuture.completedFuture(readEvents(arguments)))
        );
    }

    private static CompletableFuture<ToolResult> spawn(ToolContext context, ToolArguments arguments) {
        String name = arguments.string("name");
        return context.onServerThread(() -> spawnPosition(context, arguments))
            .thenCompose(position -> BotPlayers.spawn(context.server(), name, position))
            .thenApplyAsync(bot -> ToolResult.json(summary(bot)), context.server());
    }

    private static Vec3 spawnPosition(ToolContext context, ToolArguments arguments) {
        BlockPos spawn = context.server().overworld().getSharedSpawnPos();
        return new Vec3(
            arguments.optionalNumber("x").orElse(spawn.getX() + 0.5), arguments.optionalNumber("y").orElse((double) spawn.getY()),
            arguments.optionalNumber("z").orElse(spawn.getZ() + 0.5)
        );
    }

    private static Map<String, Object> listed(ToolContext context, BotPlayer bot) {
        boolean inGame = context.server().getPlayerList().getPlayer(bot.id()) != null;
        return inGame ? summary(bot) : Map.of("name", bot.name(), "loggingIn", true);
    }

    private static Map<String, Object> summary(BotPlayer bot) {
        Vec3 position = bot.player().position();
        return Map.of("name", bot.name(), "x", position.x, "y", position.y, "z", position.z);
    }

    private static com.google.gson.JsonObject movementSchema() {
        return InputSchema.object().required("bot", string("bot name"))
            .optional("forward", number("-1 to 1, 1 is forward"))
            .optional("strafe_left", number("-1 to 1, 1 is left"))
            .optional("jump", bool("jump whenever on the ground"))
            .optional("sneak", bool("sneak"))
            .optional("sprint", bool("sprint while moving forward"))
            .optional("yaw", number("degrees, 0 faces +z (south), 90 faces -x (west)"))
            .optional("pitch", number("degrees, -90 up, 90 down")).build();
    }

    private static ToolResult setMovement(ToolArguments arguments) {
        BotPlayer bot = ToolContext.bot(arguments.string("bot"));
        MovementInput held = bot.movement();
        MovementInput next = new MovementInput(
            arguments.optionalNumber("forward").map(Double::floatValue).orElse(held.forward()),
            arguments.optionalNumber("strafe_left").map(Double::floatValue).orElse(held.strafeLeft()),
            arguments.optionalBoolean("jump").orElse(held.jump()), arguments.optionalBoolean("sneak").orElse(held.sneak()),
            arguments.optionalBoolean("sprint").orElse(held.sprint()), arguments.optionalNumber("yaw").map(Double::floatValue).orElse(held.yaw()),
            (float) Math.max(-90.0, Math.min(90.0, arguments.optionalNumber("pitch").orElse((double) held.pitch())))
        );
        bot.setMovement(next);
        return ToolResult.json(next);
    }

    private static ToolResult readState(ToolArguments arguments) {
        BotPlayer bot = ToolContext.bot(arguments.string("bot"));
        Set<PlayerStateField> fields = EnumSet.noneOf(PlayerStateField.class);
        for (String field : arguments.strings("fields")) {
            if (!STATE_FIELDS.contains(field)) throw new ToolFailure("unknown state field " + field + "; fields are " + STATE_FIELDS);
            fields.add(PlayerStateField.valueOf(field.toUpperCase(Locale.ROOT)));
        }
        if (fields.isEmpty()) throw new ToolFailure("name at least one field: " + STATE_FIELDS);
        return ToolResult.json(bot.state(fields));
    }

    private static ToolResult readEvents(ToolArguments arguments) {
        BotPlayer bot = ToolContext.bot(arguments.string("bot"));
        BotEventPage page = bot.events(arguments.integer("since", 0, Integer.MAX_VALUE), arguments.optionalInteger("limit", 1, MAX_EVENTS).orElse(100));
        List<String> types = arguments.strings("types");
        List<BotEvent> kept = types.isEmpty() ? page.events() : page.events().stream().filter(event -> types.contains(event.type())).toList();
        return ToolResult.json(new BotEventPage(kept, page.next(), page.dropped()));
    }
}
