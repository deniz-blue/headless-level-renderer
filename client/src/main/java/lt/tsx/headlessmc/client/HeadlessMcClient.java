package lt.tsx.headlessmc.client;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.mcp.McpServer;
import lt.tsx.headlessmc.mcp.SessionTools;
import lt.tsx.headlessmc.render.LevelViews;
import lt.tsx.headlessmc.session.Extensions;
import lt.tsx.headlessmc.session.HandlerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(value = HeadlessMcClient.MOD_ID, dist = Dist.CLIENT)
public final class HeadlessMcClient {
    public static final String MOD_ID = "headlessmc";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HandlerRegistry handlers;

    public HeadlessMcClient(ModContainer container) {
        List<Extension> extensions = Extensions.discover();
        LOGGER.info("HeadlessMC client found extensions {}", extensions.stream().map(extension -> extension.getClass().getSimpleName()).toList());
        handlers = Extensions.register(extensions);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class,
            event -> ClientSessions.loggedIn(event.getPlayer().getGameProfile().getName(), event.getConnection(), handlers));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> ClientSessions.loggedOut());
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> afterTick());
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, event -> {
            if (event.getNewScreen() instanceof DisconnectedScreen screen) LOGGER.warn("HeadlessMC disconnected: {}", screen.getNarrationMessage().getString());
        });
        Integer mcpPort = Integer.getInteger(McpServer.PORT_PROPERTY);
        if (mcpPort != null) startMcp(mcpPort, container.getModInfo().getVersion().toString());
    }

    private static void afterTick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            minecraft.noRender = true;
            // Minecraft applies received light data only from LevelRenderer.renderLevel, which noRender skips.
            minecraft.level.pollLightUpdates();
            minecraft.level.getChunkSource().getLightEngine().runLightUpdates();
            // Minecraft drops particles more than 32 blocks from the main camera, which only GameRenderer.renderLevel moves.
            Entity viewer = minecraft.getCameraEntity();
            if (viewer != null) minecraft.gameRenderer.getMainCamera().setup(minecraft.level, viewer, false, false, 1.0F);
        }
        LevelViews.tickClientViews();
    }

    private static void startMcp(int port, String version) {
        Path gameDirectory = FMLPaths.GAMEDIR.get();
        Path tokenFile = gameDirectory.resolve(McpServer.TOKEN_FILE).toAbsolutePath();
        SessionTools tools = new SessionTools(new ClientSessions(), handlers.all());
        try {
            McpServer.start(port, tokenFile, tools.tools(), version);
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the MCP endpoint on port " + port, e);
        }
        LOGGER.info("MCP endpoint at http://127.0.0.1:{}{}, bearer token in {}", port, McpServer.PATH, tokenFile);
    }
}
