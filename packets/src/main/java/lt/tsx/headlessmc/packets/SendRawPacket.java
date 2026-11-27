package lt.tsx.headlessmc.packets;

import lt.tsx.headlessmc.api.Action;
import lt.tsx.headlessmc.api.Description;

@Description("Decodes a packet body with this game version's codec and sends the result. Completes once written to the connection.")
public record SendRawPacket(
    @Description("Packet id in the current protocol and sending direction") String name,
    @Description("Packet body in wire format, without the packet id") byte[] body
) implements Action<Void> {
}
