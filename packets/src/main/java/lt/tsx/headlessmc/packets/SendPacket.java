package lt.tsx.headlessmc.packets;

import com.google.gson.JsonObject;
import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Description;

@Description("Builds a packet from its fields with this game version's classes and sends it. Completes once written to the connection.")
public record SendPacket(
    @Description("Packet id in the current protocol and sending direction, such as minecraft:use_item_on") String name,
    @Description("Packet fields by their Mojang names; nested objects follow the same rules as PacketReceived") JsonObject fields
) implements Action<Void> {
}
