package blue.deniz.headlessrenderer.server.mcp;

public final class ToolFailure extends RuntimeException {
    public ToolFailure(String message) {
        super(message, null, false, false);
    }
}
