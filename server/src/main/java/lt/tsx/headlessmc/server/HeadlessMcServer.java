package lt.tsx.headlessmc.server;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.mcp.McpServer;
import lt.tsx.headlessmc.mcp.McpTool;
import lt.tsx.headlessmc.mcp.ServerLogRing;
import lt.tsx.headlessmc.mcp.SessionTools;
import lt.tsx.headlessmc.server.bot.Bots;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import org.slf4j.Logger;

@Mod(value = HeadlessMcServer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class HeadlessMcServer {
    public static final String MOD_ID = "headlessmc";
    public static final String MCP_PORT_PROPERTY = "headlessmc.mcp.port";
    public static final int DEFAULT_MCP_PORT = 25613;
    public static final String MCP_TOKEN_FILE = "mcp-token";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SERVER_LOG_LINES = 4096;
    private static HandlerRegistry handlers;

    public HeadlessMcServer(IEventBus modBus, ModContainer container) {
        List<Extension> extensions = Extensions.discover();
        LOGGER.info("HeadlessMC server found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        handlers = Extensions.register(extensions);
        modBus.addListener(RegisterConfigurationTasksEvent.class, StalledLogins::addTask);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> BotCommand.register(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> StalledLogins.registerCommand(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> Bots.tickConnections());
        ServerLogRing log = new ServerLogRing(SERVER_LOG_LINES);
        ServerLogAppender.install(log);
        String version = container.getModInfo().getVersion().toString();
        AtomicReference<McpServer> mcp = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> mcp.set(startMcp(event.getServer(), log, version)));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            McpServer endpoint = mcp.getAndSet(null);
            if (endpoint != null) endpoint.stop();
            Bots.removeAll();
            ServerSessions.closeLevels();
        });
    }

    public static HandlerRegistry handlers() {
        if (handlers == null) throw new IllegalStateException("the headlessmc server mod has not been constructed");
        return handlers;
    }

    private static McpServer startMcp(MinecraftServer server, ServerLogRing log, String version) {
        int port = Integer.getInteger(MCP_PORT_PROPERTY, DEFAULT_MCP_PORT);
        Path tokenFile = server.getServerDirectory().resolve(MCP_TOKEN_FILE).toAbsolutePath();
        ServerSessions sessions = new ServerSessions(server);
        List<McpTool> tools = new ArrayList<>(ServerTools.tools(server, sessions, log));
        tools.addAll(new SessionTools(sessions, handlers().all(), server.getServerDirectory().resolve("level-pictures").resolve("mcp")).tools());
        try {
            McpServer endpoint = McpServer.start(port, tokenFile, tools, version);
            LOGGER.info("MCP endpoint at http://127.0.0.1:{}{}, bearer token in {}", port, McpServer.path(), tokenFile);
            return endpoint;
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the MCP endpoint on port " + port, e);
        }
    }
}
