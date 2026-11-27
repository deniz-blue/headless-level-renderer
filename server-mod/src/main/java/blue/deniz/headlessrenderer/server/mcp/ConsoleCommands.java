package blue.deniz.headlessrenderer.server.mcp;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

final class ConsoleCommands {
    private static final int CONSOLE_PERMISSION = 4;

    record Outcome(String command, boolean success, int result, List<String> output) {
    }

    private ConsoleCommands() {
    }

    static Outcome run(MinecraftServer server, String command) {
        List<String> output = new ArrayList<>();
        boolean[] success = {false};
        int[] result = {0};
        ServerLevel level = server.overworld();
        CommandSourceStack source = new CommandSourceStack(
            collecting(output), Vec3.atLowerCornerOf(level.getSharedSpawnPos()), Vec2.ZERO, level, CONSOLE_PERMISSION,
            "MCP", Component.literal("MCP"), server, null
        ).withCallback((succeeded, value) -> {
            success[0] = succeeded;
            result[0] = value;
        });
        server.getCommands().performPrefixedCommand(source, command);
        return new Outcome(command, success[0], result[0], output);
    }

    private static CommandSource collecting(List<String> output) {
        return new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
    }
}
