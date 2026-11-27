package blue.deniz.botplayers;

import java.util.List;

public record BotEventPage(List<BotEvent> events, long next, long dropped) {
}
