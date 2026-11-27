package lt.tsx.headlessmc.packets;

import com.google.gson.JsonObject;
import lt.tsx.headlessmc.api.Description;
import lt.tsx.headlessmc.api.Event;

@Description("A packet the session received, with its fields read from this game version's classes")
public record PacketReceived(String name, JsonObject fields) implements Event {
}
