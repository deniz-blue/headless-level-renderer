package blue.deniz.headlessrenderer.server.mcp;

import blue.deniz.headlessrenderer.server.LevelPictureQueue;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

public final class McpServerEndpoint {
    public static final String PORT_PROPERTY = "headlessrenderer.mcp.port";
    public static final int DEFAULT_PORT = 25613;
    public static final String TOKEN_FILE = "mcp-token";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final McpHttpEndpoint http;

    private McpServerEndpoint(McpHttpEndpoint http) {
        this.http = http;
    }

    public static McpServerEndpoint start(MinecraftServer server, LevelPictureQueue pictures, TickWaits tickWaits, ServerLogRing log, String modId) {
        int port = Integer.getInteger(PORT_PROPERTY, DEFAULT_PORT);
        Path tokenFile = server.getServerDirectory().resolve(TOKEN_FILE).toAbsolutePath();
        try {
            McpToken token = McpToken.readOrCreate(tokenFile);
            McpMessages messages = new McpMessages(new McpToolCatalog(tools(new ToolContext(server, pictures, tickWaits, log))), version(modId));
            McpHttpEndpoint http = McpHttpEndpoint.start(port, token, messages);
            LOGGER.info("MCP endpoint at http://127.0.0.1:{}{}, bearer token in {}", port, McpHttpEndpoint.PATH, tokenFile);
            return new McpServerEndpoint(http);
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the MCP endpoint on port " + port, e);
        }
    }

    public void stop() {
        http.stop();
    }

    private static List<McpTool> tools(ToolContext context) {
        List<McpTool> tools = new ArrayList<>(BotTools.tools(context));
        tools.add(BotActTool.tool(context));
        tools.addAll(ServerTools.tools(context));
        tools.addAll(PictureTools.tools(context));
        tools.addAll(WorldTools.tools(context));
        return tools;
    }

    private static String version(String modId) {
        return ModList.get().getModContainerById(modId).map(container -> container.getModInfo().getVersion().toString()).orElse("unknown");
    }
}
