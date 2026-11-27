package blue.deniz.botplayers;

import java.util.Map;

public record BotEvent(long serverTick, String type, Map<String, Object> fields) {
    public static BotEvent typeOnly(long serverTick, String type) {
        return new BotEvent(serverTick, type, Map.of());
    }
}
