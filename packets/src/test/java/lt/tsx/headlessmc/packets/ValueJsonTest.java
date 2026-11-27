package lt.tsx.headlessmc.packets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.BitSet;
import com.mojang.serialization.Lifecycle;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.DefaultedMappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ValueJsonTest {
    private final ValueJson json = new ValueJson(RegistryAccess.EMPTY);

    private JsonElement write(Object value) {
        return json.toJson(value, value.getClass());
    }

    @Test
    void recordPacketWritesItsComponents() {
        assertEquals(JsonParser.parseString("{\"command\":\"list\"}"), write(new ServerboundChatCommandPacket("list")));
    }

    @Test
    void classPacketWritesItsFieldsAndEnumsByName() {
        assertEquals(JsonParser.parseString("{\"action\":\"PERFORM_RESPAWN\"}"),
            write(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN)));
        assertEquals(JsonParser.parseString("{\"id\":42}"), write(new ServerboundKeepAlivePacket(42)));
    }

    @Test
    void useItemOnReadsBackFromItsOwnJson() {
        ServerboundUseItemOnPacket packet = new ServerboundUseItemOnPacket(
            InteractionHand.OFF_HAND, new BlockHitResult(new Vec3(1.5, 65.0, -2.5), Direction.UP, new BlockPos(1, 64, -3), false), 7
        );
        JsonObject fields = write(packet).getAsJsonObject();
        JsonObject blockHit = fields.getAsJsonObject("blockHit");
        assertEquals(JsonParser.parseString("{\"x\":1,\"y\":64,\"z\":-3}"), blockHit.get("blockPos"));
        assertEquals("UP", blockHit.get("direction").getAsString());
        ServerboundUseItemOnPacket read = (ServerboundUseItemOnPacket) json.fromJson(fields, ServerboundUseItemOnPacket.class);
        assertEquals(InteractionHand.OFF_HAND, read.getHand());
        assertEquals(7, read.getSequence());
        assertEquals(new BlockPos(1, 64, -3), read.getHitResult().getBlockPos());
        assertEquals(new Vec3(1.5, 65.0, -2.5), read.getHitResult().getLocation());
        assertEquals(fields, write(read));
    }

    @Test
    void chatPacketRoundTripsInstantNullAndBitSet() {
        BitSet acknowledged = new BitSet();
        acknowledged.set(3);
        ServerboundChatPacket packet = new ServerboundChatPacket("hi", Instant.ofEpochMilli(1_700_000_000_000L), 5L, null, new LastSeenMessages.Update(2, acknowledged));
        JsonObject fields = write(packet).getAsJsonObject();
        assertTrue(fields.get("signature").isJsonNull());
        assertEquals(JsonParser.parseString("[3]"), fields.getAsJsonObject("lastSeenMessages").get("acknowledged"));
        assertEquals(packet, json.fromJson(fields, ServerboundChatPacket.class));
    }

    @Test
    void missingFieldNamesEveryExpectedField() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
            () -> json.fromJson(JsonParser.parseString("{\"hand\":\"MAIN_HAND\"}"), ServerboundUseItemOnPacket.class));
        assertTrue(failure.getMessage().contains("blockHit: net.minecraft.world.phys.BlockHitResult"), failure.getMessage());
        assertTrue(failure.getMessage().contains("sequence: int"), failure.getMessage());
    }

    @Test
    void unknownEnumNameFails() {
        assertThrows(IllegalArgumentException.class,
            () -> json.fromJson(JsonParser.parseString("{\"action\":\"FLY\"}"), ServerboundClientCommandPacket.class));
    }

    record Thing(int number) {
    }

    @Test
    void defaultedRegistryNamesOnlyItsOwnEntries() {
        DefaultedMappedRegistry<Thing> things = new DefaultedMappedRegistry<>(
            "test:first", ResourceKey.createRegistryKey(ResourceLocation.parse("test:things")), Lifecycle.stable(), false
        );
        Thing first = new Thing(1);
        Registry.register(things, ResourceLocation.parse("test:first"), first);
        ValueJson withThings = new ValueJson(new RegistryAccess.ImmutableRegistryAccess(List.of(things)).freeze());
        assertEquals("test:first", withThings.toJson(first, Thing.class).getAsString());
        assertEquals(JsonParser.parseString("{\"number\":2}"), withThings.toJson(new Thing(2), Thing.class));
        assertEquals(JsonParser.parseString("{\"id\":42}"), withThings.toJson(new ServerboundKeepAlivePacket(42), ServerboundKeepAlivePacket.class));
    }

    @Test
    void writingAnUnsupportedValueDescribesItInsteadOfThrowing() {
        JsonElement written = json.toJson(new Object(), Object.class);
        assertTrue(written.getAsString().startsWith("unsupported java.lang.Object"), written.toString());
    }
}
