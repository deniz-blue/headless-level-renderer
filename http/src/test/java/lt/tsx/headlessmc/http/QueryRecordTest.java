package lt.tsx.headlessmc.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lt.tsx.headlessmc.api.Default;
import lt.tsx.headlessmc.api.Description;
import org.junit.jupiter.api.Test;

class QueryRecordTest {
    record Eye(double x, double y, float yaw) {
    }

    record Style(@Default("70") float fov, @Default("true") boolean smooth) {
    }

    record Look(Optional<Eye> eye, @Description("pixels") @Default("854") int width, Optional<Style> style) {
    }

    record Clash(Optional<Eye> eye, int x) {
    }

    @Test
    void nestedRecordsAreFlattenedToTheirLeafNames() {
        JsonObject schema = QueryRecord.schema(Look.class);
        assertEquals(List.of("x", "y", "yaw", "width", "fov", "smooth"), List.copyOf(schema.getAsJsonObject("properties").keySet()));
        assertEquals("pixels", schema.getAsJsonObject("properties").getAsJsonObject("width").get("description").getAsString());
        assertEquals(854, schema.getAsJsonObject("properties").getAsJsonObject("width").get("default").getAsInt());
        assertEquals(false, schema.has("required"));
    }

    @Test
    void parametersAreTypedFromTheRecordAndNestedAgain() {
        JsonObject json = QueryRecord.toJson(Look.class, Map.of("x", "1.5", "y", "-60", "yaw", "90", "smooth", "false"));
        assertEquals(JsonParser.parseString("{\"eye\":{\"x\":1.5,\"y\":-60,\"yaw\":90},\"style\":{\"smooth\":false}}"), json);
        Look look = (Look) RecordJson.recordFromJson(json, Look.class);
        assertEquals(new Look(Optional.of(new Eye(1.5, -60, 90)), 854, Optional.of(new Style(70, false))), look);
    }

    @Test
    void anOptionalRecordWithNoParametersIsLeftOut() {
        assertEquals(JsonParser.parseString("{\"width\":100}"), QueryRecord.toJson(Look.class, Map.of("width", "100")));
    }

    @Test
    void badValuesAndUnknownParametersAreRefused() {
        assertEquals("width must be a number", assertThrows(RequestFailure.class, () -> QueryRecord.toJson(Look.class, Map.of("width", "wide"))).getMessage());
        assertEquals("smooth must be true or false", assertThrows(RequestFailure.class, () -> QueryRecord.toJson(Look.class, Map.of("smooth", "yes"))).getMessage());
        assertEquals("unknown parameter depth", assertThrows(RequestFailure.class, () -> QueryRecord.toJson(Look.class, Map.of("depth", "1"))).getMessage());
    }

    @Test
    void twoLeavesWithTheSameNameAreAProgrammingError() {
        assertThrows(IllegalStateException.class, () -> QueryRecord.schema(Clash.class));
    }
}
