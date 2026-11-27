package lt.tsx.headlessmc.packets;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.codec.IdDispatchCodec;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.CommonPacketTypes;
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes;
import net.minecraft.network.protocol.cookie.CookiePacketTypes;
import net.minecraft.network.protocol.game.GamePacketTypes;
import net.minecraft.network.protocol.handshake.HandshakePacketTypes;
import net.minecraft.network.protocol.login.LoginPacketTypes;
import net.minecraft.network.protocol.ping.PingPacketTypes;
import net.minecraft.network.protocol.status.StatusPacketTypes;
import net.minecraft.resources.ResourceLocation;

public final class PacketTypes {
    private static final List<Class<?>> TYPE_TABLES = List.of(
        GamePacketTypes.class, CommonPacketTypes.class, ConfigurationPacketTypes.class, CookiePacketTypes.class,
        LoginPacketTypes.class, PingPacketTypes.class, StatusPacketTypes.class, HandshakePacketTypes.class
    );
    private static volatile Map<PacketType<?>, Class<?>> packetClasses;

    private PacketTypes() {
    }

    public static Map<PacketType<?>, Integer> ids(ProtocolInfo<?> protocol) {
        if (!(protocol.codec() instanceof IdDispatchCodec<?, ?, ?> dispatch)) {
            throw new IllegalStateException("protocol " + protocol.id().id() + " does not dispatch by packet id");
        }
        Map<PacketType<?>, Integer> ids = new HashMap<>();
        dispatch.toId.object2IntEntrySet().forEach(entry -> ids.put((PacketType<?>) entry.getKey(), entry.getIntValue()));
        return ids;
    }

    public static PacketType<?> find(ProtocolInfo<?> protocol, String name) {
        ResourceLocation id = ResourceLocation.parse(name);
        return ids(protocol).keySet().stream()
            .filter(type -> type.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException(
                "no " + protocol.flow().id() + " packet " + id + " in protocol " + protocol.id().id() + "; known: "
                    + ids(protocol).keySet().stream().map(type -> type.id().toString()).sorted().toList()
            ));
    }

    public static Optional<Class<?>> packetClass(PacketType<?> type) {
        return Optional.ofNullable(packetClasses().get(type));
    }

    private static Map<PacketType<?>, Class<?>> packetClasses() {
        Map<PacketType<?>, Class<?>> classes = packetClasses;
        if (classes != null) return classes;
        Map<PacketType<?>, Class<?>> found = new HashMap<>();
        for (Class<?> table : TYPE_TABLES) {
            for (Field field : table.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || field.getType() != PacketType.class) continue;
                if (!(field.getGenericType() instanceof ParameterizedType generic)) continue;
                if (!(generic.getActualTypeArguments()[0] instanceof Class<?> packetClass)) continue;
                try {
                    field.setAccessible(true);
                    found.put((PacketType<?>) field.get(null), packetClass);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    throw new IllegalStateException("cannot read " + table.getSimpleName() + "." + field.getName(), e);
                }
            }
        }
        packetClasses = Map.copyOf(found);
        return packetClasses;
    }
}
