package blue.deniz.headlessrenderer.server;

import blue.deniz.botplayers.BotPlayer;
import blue.deniz.botplayers.BotPlayers;
import blue.deniz.botplayers.MovementInput;
import blue.deniz.botplayers.PlayerStateField;
import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.EnumSet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

final class BotCommand {
    private static final Gson JSON = new Gson();
    private static final Logger LOGGER = LogUtils.getLogger();

    private BotCommand() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, BotWalks walks, TickTimings timings) {
        LiteralArgumentBuilder<CommandSourceStack> bot = Commands.literal("bot").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
        bot.then(Commands.literal("spawn").then(name().executes(context -> spawn(context, 0, 0))
            .then(Commands.argument("position", Vec3Argument.vec3()).executes(BotCommand::spawnAt))));
        bot.then(Commands.literal("spawnmany").then(Commands.argument("prefix", StringArgumentType.word())
            .then(Commands.argument("count", IntegerArgumentType.integer(1, 200)).executes(BotCommand::spawnMany))));
        bot.then(Commands.literal("remove").then(name().executes(context -> remove(context))));
        bot.then(Commands.literal("removeall").executes(context -> removeAll(context)));
        bot.then(Commands.literal("list").executes(context -> list(context)));
        bot.then(Commands.literal("state").then(name().executes(BotCommand::state)));
        bot.then(Commands.literal("events").then(name().then(Commands.argument("since", LongArgumentType.longArg(0)).executes(BotCommand::events))));
        bot.then(Commands.literal("say").then(name().then(Commands.argument("text", StringArgumentType.greedyString()).executes(BotCommand::say))));
        bot.then(Commands.literal("hotbar").then(name().then(Commands.argument("slot", IntegerArgumentType.integer(0, 8)).executes(BotCommand::hotbar))));
        bot.then(Commands.literal("place").then(name().then(Commands.argument("block", BlockPosArgument.blockPos()).executes(BotCommand::place))));
        bot.then(Commands.literal("move").then(name().then(Commands.argument("forward", FloatArgumentType.floatArg(-1, 1))
            .then(Commands.argument("jump", BoolArgumentType.bool()).then(Commands.argument("sprint", BoolArgumentType.bool()).executes(BotCommand::move))))));
        bot.then(Commands.literal("look").then(name().then(Commands.argument("yaw", FloatArgumentType.floatArg()).executes(BotCommand::look))));
        bot.then(Commands.literal("walkto").then(name().then(Commands.argument("x", DoubleArgumentType.doubleArg())
            .then(Commands.argument("z", DoubleArgumentType.doubleArg()).executes(context -> walkTo(context, walks))))));
        bot.then(Commands.literal("timeticks").then(Commands.argument("label", StringArgumentType.word())
            .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 100000)).executes(context -> timeTicks(context, timings)))));
        bot.then(Commands.literal("heap").executes(context -> heap(context)));
        dispatcher.register(bot);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> name() {
        return Commands.argument("name", StringArgumentType.word());
    }

    private static int spawnAt(CommandContext<CommandSourceStack> context) {
        Vec3 position = Vec3Argument.getVec3(context, "position");
        return spawn(context, position.x, position.z, position.y);
    }

    private static int spawn(CommandContext<CommandSourceStack> context, double x, double z) {
        Vec3 position = context.getSource().getPosition();
        return spawn(context, x == 0 && z == 0 ? position.x : x, x == 0 && z == 0 ? position.z : z, position.y);
    }

    private static int spawn(CommandContext<CommandSourceStack> context, double x, double z, double y) {
        String name = StringArgumentType.getString(context, "name");
        spawnTimed(context.getSource(), name, new Vec3(x, y, z));
        return 1;
    }

    private static void spawnTimed(CommandSourceStack source, String name, Vec3 position) {
        long started = System.nanoTime();
        BotPlayers.spawn(source.getServer(), name, position).whenComplete((bot, failure) -> {
            long milliseconds = (System.nanoTime() - started) / 1_000_000;
            if (failure == null) LOGGER.info("bot spawn time: {} {} ms", name, milliseconds);
            else LOGGER.error("bot spawn failed: {}", failure.getMessage());
        });
    }

    private static int spawnMany(CommandContext<CommandSourceStack> context) {
        String prefix = StringArgumentType.getString(context, "prefix");
        int count = IntegerArgumentType.getInteger(context, "count");
        Vec3 origin = context.getSource().getPosition();
        int side = (int) Math.ceil(Math.sqrt(count));
        for (int index = 0; index < count; index++) {
            Vec3 position = new Vec3(origin.x + (index % side) * 8, origin.y, origin.z + (index / side) * 8);
            spawnTimed(context.getSource(), prefix + index, position);
        }
        return count;
    }

    private static int remove(CommandContext<CommandSourceStack> context) {
        return withBot(context, bot -> BotPlayers.remove(bot));
    }

    private static int removeAll(CommandContext<CommandSourceStack> context) {
        int count = BotPlayers.all().size();
        BotPlayers.all().forEach(BotPlayers::remove);
        context.getSource().sendSuccess(() -> Component.literal("removed " + count), false);
        return count;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal(BotPlayers.all().stream().map(BotPlayer::name).toList().toString()), false);
        return BotPlayers.all().size();
    }

    private static int state(CommandContext<CommandSourceStack> context) {
        return withBot(context, bot -> reply(context, JSON.toJson(bot.state(EnumSet.allOf(PlayerStateField.class)))));
    }

    private static int events(CommandContext<CommandSourceStack> context) {
        long since = LongArgumentType.getLong(context, "since");
        return withBot(context, bot -> reply(context, JSON.toJson(bot.events(since, 60))));
    }

    private static int say(CommandContext<CommandSourceStack> context) {
        return withBot(context, bot -> bot.actions().chat(StringArgumentType.getString(context, "text")));
    }

    private static int hotbar(CommandContext<CommandSourceStack> context) {
        return withBot(context, bot -> bot.actions().selectHotbarSlot(IntegerArgumentType.getInteger(context, "slot")));
    }

    private static int place(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var target = BlockPosArgument.getBlockPos(context, "block");
        return withBot(context, bot -> {
            bot.actions().useItemOnBlock(InteractionHand.MAIN_HAND, target.below(), Direction.UP);
            bot.actions().swing(InteractionHand.MAIN_HAND);
        });
    }

    private static int move(CommandContext<CommandSourceStack> context) {
        float forward = FloatArgumentType.getFloat(context, "forward");
        boolean jump = BoolArgumentType.getBool(context, "jump");
        boolean sprint = BoolArgumentType.getBool(context, "sprint");
        return withBot(context, bot -> bot.setMovement(new MovementInput(forward, 0, jump, false, sprint, bot.movement().yaw(), bot.movement().pitch())));
    }

    private static int look(CommandContext<CommandSourceStack> context) {
        float yaw = FloatArgumentType.getFloat(context, "yaw");
        return withBot(context, bot -> bot.setMovement(bot.movement().withLook(yaw, 0)));
    }

    private static int walkTo(CommandContext<CommandSourceStack> context, BotWalks walks) {
        double x = DoubleArgumentType.getDouble(context, "x");
        double z = DoubleArgumentType.getDouble(context, "z");
        return withBot(context, bot -> walks.start(bot, x, z));
    }

    private static int timeTicks(CommandContext<CommandSourceStack> context, TickTimings timings) {
        timings.measure(StringArgumentType.getString(context, "label"), IntegerArgumentType.getInteger(context, "ticks"));
        return 1;
    }

    private static int heap(CommandContext<CommandSourceStack> context) {
        System.gc();
        Runtime runtime = Runtime.getRuntime();
        long usedMegabytes = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        context.getSource().sendSuccess(() -> Component.literal("heap used " + usedMegabytes + " MB with " + BotPlayers.all().size() + " bots"), false);
        return (int) usedMegabytes;
    }

    private static int reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int withBot(CommandContext<CommandSourceStack> context, java.util.function.Consumer<BotPlayer> action) {
        String name = StringArgumentType.getString(context, "name");
        var bot = BotPlayers.find(name);
        if (bot.isEmpty()) {
            context.getSource().sendFailure(Component.literal("no bot named " + name));
            return 0;
        }
        action.accept(bot.get());
        return 1;
    }
}
