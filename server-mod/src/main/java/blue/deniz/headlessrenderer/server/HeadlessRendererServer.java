package blue.deniz.headlessrenderer.server;

import blue.deniz.headlessrenderer.server.mcp.McpServerEndpoint;
import blue.deniz.headlessrenderer.server.mcp.ServerLogAppender;
import blue.deniz.headlessrenderer.server.mcp.ServerLogRing;
import blue.deniz.headlessrenderer.server.mcp.TickWaits;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;

@Mod(value = HeadlessRendererServer.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class HeadlessRendererServer {
    public static final String MOD_ID = "headlessrendererserver";
    private static final int SERVER_LOG_LINES = 4096;

    public HeadlessRendererServer(IEventBus modBus) {
        modBus.addListener(RegisterClientExtensionsEvent.class, HeadlessRendererServer::registerNeoForgeFluidTextures);
        modBus.addListener(RegisterConfigurationTasksEvent.class, StalledLogins::addTask);
        LevelPictureQueue queue = new LevelPictureQueue();
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> LevelPictureCommand.register(event.getDispatcher(), queue));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> queue.tick());
        BotWalks walks = new BotWalks();
        TickTimings timings = new TickTimings();
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> BotCommand.register(event.getDispatcher(), walks, timings));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> StalledLogins.registerCommand(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, event -> {
            timings.tickStarted();
            walks.tick();
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> timings.tickFinished());
        ServerLogRing log = new ServerLogRing(SERVER_LOG_LINES);
        ServerLogAppender.install(log);
        TickWaits tickWaits = new TickWaits();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tickWaits.tickEnded());
        AtomicReference<McpServerEndpoint> mcp = new AtomicReference<>();
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> mcp.set(McpServerEndpoint.start(event.getServer(), queue, tickWaits, log, MOD_ID)));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            McpServerEndpoint endpoint = mcp.getAndSet(null);
            if (endpoint != null) endpoint.stop();
        });
    }

    private static void registerNeoForgeFluidTextures(RegisterClientExtensionsEvent event) {
        try {
            Method register = Class.forName("net.neoforged.neoforge.client.ClientNeoForgeMod")
                .getDeclaredMethod("onRegisterClientExtensions", RegisterClientExtensionsEvent.class);
            register.setAccessible(true);
            register.invoke(null, event);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not register NeoForge's water and lava textures", e);
        }
    }
}
