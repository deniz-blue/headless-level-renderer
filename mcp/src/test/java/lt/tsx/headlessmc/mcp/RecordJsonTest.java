package lt.tsx.headlessmc.mcp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lt.tsx.headlessmc.api.Description;
import org.junit.jupiter.api.Test;

class RecordJsonTest {
    enum Hand { MAIN_HAND, OFF_HAND }

    record Camera(double x, float yaw) {
    }

    record Request(@Description("who") String name, int count, Optional<Camera> camera, Hand hand, byte[] body, JsonObject fields, List<String> tags) {
    }

    record Received(String text, Optional<UUID> sender) {
    }

    @Test
    void schemaFollowsRecordComponents() {
        JsonObject schema = RecordJson.recordSchema(Request.class);
        assertEquals(JsonParser.parseString("[\"name\",\"count\",\"hand\",\"body\",\"fields\",\"tags\"]"), schema.get("required"));
        JsonObject properties = schema.getAsJsonObject("properties");
        assertEquals("who", properties.getAsJsonObject("name").get("description").getAsString());
        assertEquals("integer", properties.getAsJsonObject("count").get("type").getAsString());
        assertEquals(JsonParser.parseString("[\"MAIN_HAND\",\"OFF_HAND\"]"), properties.getAsJsonObject("hand").get("enum"));
        assertEquals("object", properties.getAsJsonObject("camera").get("type").getAsString());
        assertEquals("base64", properties.getAsJsonObject("body").get("contentEncoding").getAsString());
        assertEquals("array", properties.getAsJsonObject("tags").get("type").getAsString());
    }

    @Test
    void argumentsBuildTheRecord() {
        Request request = (Request) RecordJson.recordFromJson(JsonParser.parseString(
            "{\"name\":\"a\",\"count\":2,\"camera\":{\"x\":1.5,\"yaw\":90},\"hand\":\"OFF_HAND\",\"body\":\"AQI=\",\"fields\":{\"k\":1},\"tags\":[\"t\"]}"), Request.class);
        assertEquals(2, request.count());
        assertEquals(Optional.of(new Camera(1.5, 90.0F)), request.camera());
        assertEquals(Hand.OFF_HAND, request.hand());
        assertArrayEquals(new byte[] {1, 2}, request.body());
        assertEquals(List.of("t"), request.tags());
    }

    @Test
    void missingOptionalIsEmptyButMissingRequiredFails() {
        Request request = (Request) RecordJson.recordFromJson(JsonParser.parseString(
            "{\"name\":\"a\",\"count\":2,\"hand\":\"MAIN_HAND\",\"body\":\"\",\"fields\":{},\"tags\":[]}"), Request.class);
        assertEquals(Optional.empty(), request.camera());
        ToolFailure failure = assertThrows(ToolFailure.class, () -> RecordJson.recordFromJson(JsonParser.parseString("{\"name\":\"a\"}"), Request.class));
        assertEquals("count is required", failure.getMessage());
    }

    @Test
    void wrongTypesAndUnknownFieldsFail() {
        assertThrows(ToolFailure.class, () -> RecordJson.recordFromJson(JsonParser.parseString("{\"x\":1.5,\"yaw\":1,\"z\":2}"), Camera.class));
        assertThrows(ToolFailure.class, () -> RecordJson.recordFromJson(JsonParser.parseString("{\"x\":\"far\",\"yaw\":1}"), Camera.class));
        assertThrows(ToolFailure.class, () -> RecordJson.recordFromJson(JsonParser.parseString(
            "{\"name\":\"a\",\"count\":2.5,\"hand\":\"MAIN_HAND\",\"body\":\"\",\"fields\":{},\"tags\":[]}"), Request.class));
    }

    @Test
    void eventsWriteOptionalsAsValueOrNull() {
        UUID sender = UUID.fromString("00000000-0000-0000-0000-000000000001");
        assertEquals(JsonParser.parseString("{\"text\":\"hi\",\"sender\":\"" + sender + "\"}"), RecordJson.toJson(new Received("hi", Optional.of(sender))));
        assertEquals(JsonParser.parseString("{\"text\":\"hi\",\"sender\":null}"), RecordJson.toJson(new Received("hi", Optional.empty())));
    }

    @Test
    void toolNamesAreSnakeCase() {
        assertEquals("send_raw_packet", SessionTools.snakeCase("SendRawPacket"));
        assertEquals("chat", SessionTools.snakeCase("Chat"));
    }
}
