package lt.tsx.headlessmc.server;

import com.mojang.logging.LogUtils;
import cpw.mods.modlauncher.Launcher;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.mcp.McpServer;
import lt.tsx.headlessmc.mcp.McpTool;
import lt.tsx.headlessmc.mcp.SessionTools;
import lt.tsx.headlessmc.server.bot.Bots;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

@Mod(value = HeadlessMcServer.MOD_ID, dist = {Dist.DEDICATED_SERVER, Dist.CLIENT})
public final class HeadlessMcServer {
    public static final String MOD_ID = "headlessmc";
    public static final int DEFAULT_MCP_PORT = 25613;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HandlerRegistry handlers;

    public HeadlessMcServer(ModContainer container) {
        if (!onDedicatedServer()) return;
        List<Extension> extensions = Extensions.discover();
        LOGGER.info("HeadlessMC server found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        handlers = Extensions.register(extensions);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> Bots.tickConnections());
        String version = container.getModInfo().getVersion().toString();
        AtomicReference<McpServer> mcp = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> mcp.set(startMcp(event.getServer(), version)));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            McpServer endpoint = mcp.getAndSet(null);
            if (endpoint != null) endpoint.stop();
            Bots.removeAll();
            ServerSessions.closeLevels();
        });
    }

    private static boolean onDedicatedServer() {
        return Launcher.INSTANCE.environment().findLaunchHandler(FMLLoader.launcherHandlerName())
            .map(handler -> ((CommonLaunchHandler) handler).getDist().isDedicatedServer())
            .orElse(false);
    }

    public static HandlerRegistry handlers() {
        if (handlers == null) throw new IllegalStateException("the headlessmc server mod has not been constructed");
        return handlers;
    }

    private static McpServer startMcp(MinecraftServer server, String version) {
        int port = Integer.getInteger(McpServer.PORT_PROPERTY, DEFAULT_MCP_PORT);
        Path tokenFile = server.getServerDirectory().resolve(McpServer.TOKEN_FILE).toAbsolutePath();
        List<McpTool> tools = new ArrayList<>(ServerTools.tools(server));
        tools.addAll(new SessionTools(new ServerSessions(server), handlers().all()).tools());
        try {
            McpServer endpoint = McpServer.start(port, tokenFile, tools, version);
            LOGGER.info("MCP endpoint at http://127.0.0.1:{}{}, bearer token in {}", port, McpServer.PATH, tokenFile);
            return endpoint;
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the MCP endpoint on port " + port, e);
        }
    }
}
