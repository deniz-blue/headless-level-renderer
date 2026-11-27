package lt.tsx.headlessmc.mcp;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public final class McpServer {
    private final McpHttpEndpoint http;

    private McpServer(McpHttpEndpoint http) {
        this.http = http;
    }

    public static McpServer start(int port, Path tokenFile, List<McpTool> tools, String version) throws IOException {
        McpToken token = McpToken.readOrCreate(tokenFile);
        return new McpServer(McpHttpEndpoint.start(port, token, new McpMessages(new McpToolCatalog(tools), version)));
    }

    public static String path() {
        return McpHttpEndpoint.PATH;
    }

    public void stop() {
        http.stop();
    }
}
