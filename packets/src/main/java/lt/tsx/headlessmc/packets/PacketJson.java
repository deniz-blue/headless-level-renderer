package lt.tsx.headlessmc.packets;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.VarInt;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;

public final class PacketJson {
    private PacketJson() {
    }

    public static JsonObject fields(Packet<?> packet, RegistryAccess registries) {
        JsonElement json = new ValueJson(registries).toJson(packet, packet.getClass());
        if (json.isJsonObject()) return json.getAsJsonObject();
        JsonObject wrapped = new JsonObject();
        wrapped.add("value", json);
        return wrapped;
    }

    public static Packet<?> build(ProtocolInfo<?> protocol, String name, JsonObject fields, RegistryAccess registries) {
        PacketType<?> type = PacketTypes.find(protocol, name);
        Class<?> packetClass = PacketTypes.packetClass(type).orElseThrow(() -> new IllegalArgumentException("no packet class known for " + type.id()));
        Packet<?> built = (Packet<?>) new ValueJson(registries).fromJson(fields, packetClass);
        return roundTrip(protocol, built);
    }

    public static Packet<?> decodeBody(ProtocolInfo<?> protocol, String name, byte[] body) {
        PacketType<?> type = PacketTypes.find(protocol, name);
        ByteBuf buffer = Unpooled.buffer();
        try {
            VarInt.write(buffer, PacketTypes.ids(protocol).get(type));
            buffer.writeBytes(body);
            Packet<?> packet = protocol.codec().decode(buffer);
            if (buffer.isReadable()) throw new IllegalArgumentException(name + " left " + buffer.readableBytes() + " bytes of the body unread");
            return packet;
        } finally {
            buffer.release();
        }
    }

    public static byte[] encodeBody(ProtocolInfo<?> protocol, Packet<?> packet) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            encode(protocol, buffer, packet);
            VarInt.read(buffer);
            byte[] body = new byte[buffer.readableBytes()];
            buffer.readBytes(body);
            return body;
        } finally {
            buffer.release();
        }
    }

    private static Packet<?> roundTrip(ProtocolInfo<?> protocol, Packet<?> packet) {
        ByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            encode(protocol, buffer, packet);
            return protocol.codec().decode(buffer);
        } finally {
            buffer.release();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void encode(ProtocolInfo<?> protocol, ByteBuf buffer, Packet<?> packet) {
        ((ProtocolInfo) protocol).codec().encode(buffer, packet);
    }
}
