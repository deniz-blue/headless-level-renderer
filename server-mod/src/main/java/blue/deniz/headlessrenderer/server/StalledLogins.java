package blue.deniz.headlessrenderer.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;

final class StalledLogins {
    private static final AtomicBoolean ENABLED = new AtomicBoolean();

    private record NeverFinishes() implements ConfigurationTask {
        private static final Type TYPE = new Type("headlessrendererserver:never_finishes");

        @Override
        public void start(Consumer<Packet<?>> sender) {
        }

        @Override
        public Type type() {
            return TYPE;
        }
    }

    private StalledLogins() {
    }

    static void addTask(RegisterConfigurationTasksEvent event) {
        if (ENABLED.get()) event.register(new NeverFinishes());
    }

    static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bot").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.literal("stalllogins").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(context -> {
                ENABLED.set(BoolArgumentType.getBool(context, "enabled"));
                context.getSource().sendSuccess(() -> Component.literal("new logins stall: " + ENABLED.get()), false);
                return 1;
            }))));
    }
}
