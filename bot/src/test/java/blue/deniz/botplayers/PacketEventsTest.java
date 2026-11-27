package blue.deniz.botplayers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.junit.jupiter.api.Test;

class PacketEventsTest {
    @Test
    void systemChatKeepsTextAndOverlayFlag() {
        BotEvent event = PacketEvents.toEvent(new ClientboundSystemChatPacket(Component.literal("hello"), false), 12);
        assertEquals("system_chat", event.type());
        assertEquals(12, event.serverTick());
        assertEquals(Map.of("text", "hello", "overlay", false), event.fields());
    }

    @Test
    void titleAndActionBarKeepText() {
        assertEquals(Map.of("text", "big"), PacketEvents.toEvent(new ClientboundSetTitleTextPacket(Component.literal("big")), 0).fields());
        assertEquals(Map.of("text", "small"), PacketEvents.toEvent(new ClientboundSetActionBarTextPacket(Component.literal("small")), 0).fields());
    }

    @Test
    void healthKeepsHealthFoodAndSaturation() {
        BotEvent event = PacketEvents.toEvent(new ClientboundSetHealthPacket(18.0F, 17, 3.0F), 99);
        assertEquals("set_health", event.type());
        assertEquals(Map.of("health", 18.0F, "food", 17, "saturation", 3.0F), event.fields());
    }

    @Test
    void disconnectKeepsTheReason() {
        BotEvent event = PacketEvents.toEvent(new ClientboundDisconnectPacket(Component.literal("Timed out")), 1);
        assertEquals("disconnect", event.type());
        assertEquals(Map.of("reason", "Timed out"), event.fields());
    }

    @Test
    void unmappedPacketsKeepOnlyTheirTypeName() {
        BotEvent event = PacketEvents.toEvent(new ClientboundSetTimePacket(100, 200, true), 8);
        assertEquals("set_time", event.type());
        assertTrue(event.fields().isEmpty());
    }
}
