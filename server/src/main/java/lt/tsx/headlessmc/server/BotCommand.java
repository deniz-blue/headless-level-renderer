package lt.tsx.headlessmc.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import java.util.function.Consumer;
import lt.tsx.headlessmc.chat.Chat;
import lt.tsx.headlessmc.server.bot.BotSession;
import lt.tsx.headlessmc.server.bot.Bots;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

final class BotCommand {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SPAWN_GRID_SPACING = 8;

    private BotCommand() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> bot = Commands.literal("bot").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
        bot.then(Commands.literal("spawn").then(name()
            .executes(context -> spawn(context, context.getSource().getPosition()))
            .then(Commands.argument("position", Vec3Argument.vec3()).executes(context -> spawn(context, Vec3Argument.getVec3(context, "position"))))));
        bot.then(Commands.literal("spawnmany").then(Commands.argument("prefix", StringArgumentType.word())
            .then(Commands.argument("count", IntegerArgumentType.integer(1, 200)).executes(BotCommand::spawnMany))));
        bot.then(Commands.literal("remove").then(name().executes(context -> withBot(context, Bots::remove))));
        bot.then(Commands.literal("removeall").executes(BotCommand::removeAll));
        bot.then(Commands.literal("list").executes(BotCommand::list));
        bot.then(Commands.literal("say").then(name().then(Commands.argument("text", StringArgumentType.greedyString())
            .executes(context -> withBot(context, session -> session.perform(new Chat(StringArgumentType.getString(context, "text"))))))));
        bot.then(Commands.literal("heap").executes(BotCommand::heap));
        dispatcher.register(bot);
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> name() {
        return Commands.argument("name", StringArgumentType.word());
    }

    private static int spawn(CommandContext<CommandSourceStack> context, Vec3 position) {
        spawnTimed(context.getSource(), StringArgumentType.getString(context, "name"), position);
        return 1;
    }

    private static void spawnTimed(CommandSourceStack source, String name, Vec3 position) {
        long started = System.nanoTime();
        ServerSessions.spawnBot(source.getServer(), name, position).whenComplete((bot, failure) -> {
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
            Vec3 position = new Vec3(origin.x + (index % side) * SPAWN_GRID_SPACING, origin.y, origin.z + (index / side) * SPAWN_GRID_SPACING);
            spawnTimed(context.getSource(), prefix + index, position);
        }
        return count;
    }

    private static int removeAll(CommandContext<CommandSourceStack> context) {
        int count = Bots.all().size();
        Bots.removeAll();
        context.getSource().sendSuccess(() -> Component.literal("removed " + count), false);
        return count;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal(Bots.all().stream().map(BotSession::name).toList().toString()), false);
        return Bots.all().size();
    }

    private static int heap(CommandContext<CommandSourceStack> context) {
        System.gc();
        Runtime runtime = Runtime.getRuntime();
        long usedMegabytes = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        context.getSource().sendSuccess(() -> Component.literal("heap used " + usedMegabytes + " MB with " + Bots.all().size() + " bots"), false);
        return (int) usedMegabytes;
    }

    private static int withBot(CommandContext<CommandSourceStack> context, Consumer<BotSession> action) {
        String name = StringArgumentType.getString(context, "name");
        var bot = Bots.find(name);
        if (bot.isEmpty()) {
            context.getSource().sendFailure(Component.literal("no bot named " + name));
            return 0;
        }
        action.accept(bot.get());
        return 1;
    }
}
