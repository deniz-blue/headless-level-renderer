package blue.deniz.headlessrenderer.server.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class McpMessagesTest {
    private static final McpTool ECHO = new McpTool("echo", "answers its text", InputSchema.object().required("text", InputSchema.string("text")).build(),
        arguments -> CompletableFuture.completedFuture(ToolResult.text(arguments.string("text"))));
    private static final McpTool BROKEN = new McpTool("broken", "always throws", InputSchema.object().build(), arguments -> {
        throw new IllegalStateException("internal detail");
    });
    private final McpMessages messages = new McpMessages(new McpToolCatalog(List.of(ECHO, BROKEN)), "test");

    private Optional<JsonObject> answer(String message) {
        return messages.answer(JsonParser.parseString(message).getAsJsonObject()).join();
    }

    private JsonObject result(String message) {
        return answer(message).orElseThrow().getAsJsonObject("result");
    }

    @Test
    void initializeKeepsASupportedRequestedVersion() {
        JsonObject result = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}");
        assertEquals("2025-06-18", result.get("protocolVersion").getAsString());
        assertTrue(result.getAsJsonObject("capabilities").has("tools"));
    }

    @Test
    void initializeAnswersTheNewestVersionForAnUnknownOne() {
        JsonObject result = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"1999-01-01\"}}");
        assertEquals("2025-11-25", result.get("protocolVersion").getAsString());
    }

    @Test
    void notificationsGetNoAnswer() {
        assertTrue(answer("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}").isEmpty());
    }

    @Test
    void pingAnswersAnEmptyResultWithTheSameId() {
        JsonObject answer = answer("{\"jsonrpc\":\"2.0\",\"id\":\"abc\",\"method\":\"ping\"}").orElseThrow();
        assertEquals("abc", answer.get("id").getAsString());
        assertEquals(0, answer.getAsJsonObject("result").size());
    }

    @Test
    void unknownMethodIsAProtocolError() {
        JsonObject answer = answer("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"resources/list\"}").orElseThrow();
        assertEquals(-32601, answer.getAsJsonObject("error").get("code").getAsInt());
    }

    @Test
    void toolsListHasTheSchemas() {
        JsonObject tool = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}").getAsJsonArray("tools").get(0).getAsJsonObject();
        assertEquals("echo", tool.get("name").getAsString());
        assertEquals("text", tool.getAsJsonObject("inputSchema").getAsJsonArray("required").get(0).getAsString());
    }

    @Test
    void toolCallAnswersContent() {
        JsonObject result = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}}");
        assertFalse(result.get("isError").getAsBoolean());
        assertEquals("hi", result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void badArgumentIsAToolErrorWithAPlainMessage() {
        JsonObject result = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":5}}}");
        assertTrue(result.get("isError").getAsBoolean());
        assertEquals("text must be a string", result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void unexpectedExceptionIsAToolErrorWithoutAStackTrace() {
        JsonObject result = result("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"broken\"}}");
        String text = result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
        assertTrue(result.get("isError").getAsBoolean());
        assertEquals("broken failed: java.lang.IllegalStateException: internal detail (stack trace in the server log)", text);
    }

    @Test
    void unknownToolIsAProtocolError() {
        JsonObject answer = answer("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"nope\"}}").orElseThrow();
        assertEquals(-32602, answer.getAsJsonObject("error").get("code").getAsInt());
    }
}
