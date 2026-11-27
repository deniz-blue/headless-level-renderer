package lt.tsx.headlessmc.server.bot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ServerboundSelectKnownPacks;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.world.entity.RelativeMovement;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequiredRepliesTest {
    private static <T extends Packet<?>> T replyOfType(Packet<?> clientbound, Class<T> type) {
        Optional<Packet<?>> reply = RequiredReplies.replyTo(clientbound);
        assertTrue(reply.isPresent(), clientbound.type().id() + " needs a reply");
        return assertInstanceOf(type, reply.get());
    }

    @Test
    void keepAliveEchoesTheSameId() {
        assertEquals(123456789012L, replyOfType(new ClientboundKeepAlivePacket(123456789012L), ServerboundKeepAlivePacket.class).getId());
    }

    @Test
    void pingEchoesTheSameId() {
        assertEquals(77, replyOfType(new ClientboundPingPacket(77), ServerboundPongPacket.class).getId());
    }

    @Test
    void knownPacksAreAcceptedAsOffered() {
        List<KnownPack> offered = List.of(new KnownPack("minecraft", "core", "1.21.1"));
        assertEquals(offered, replyOfType(new ClientboundSelectKnownPacks(offered), ServerboundSelectKnownPacks.class).knownPacks());
    }

    @Test
    void finishConfigurationIsAnswered() {
        replyOfType(ClientboundFinishConfigurationPacket.INSTANCE, ServerboundFinishConfigurationPacket.class);
    }

    @Test
    void teleportIsConfirmedWithItsId() {
        ClientboundPlayerPositionPacket teleport = new ClientboundPlayerPositionPacket(1, 2, 3, 0, 0, Set.<RelativeMovement>of(), 41);
        assertEquals(41, replyOfType(teleport, ServerboundAcceptTeleportationPacket.class).getId());
    }

    @Test
    void chunkBatchAsksForTheMaximumChunkRate() {
        float desired = replyOfType(new ClientboundChunkBatchFinishedPacket(9), ServerboundChunkBatchReceivedPacket.class).desiredChunksPerTick();
        assertEquals(64.0F, desired);
    }

    @Test
    void resourcePackReportsSuccessWithItsId() {
        UUID id = UUID.randomUUID();
        ServerboundResourcePackPacket reply = replyOfType(new ClientboundResourcePackPushPacket(id, "http://localhost/pack.zip", "", true, Optional.empty()), ServerboundResourcePackPacket.class);
        assertEquals(id, reply.id());
        assertEquals(ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED, reply.action());
    }

    @Test
    void cookieRequestGetsAnEmptyResponse() {
        ResourceLocation key = ResourceLocation.fromNamespaceAndPath("test", "cookie");
        ServerboundCookieResponsePacket reply = replyOfType(new ClientboundCookieRequestPacket(key), ServerboundCookieResponsePacket.class);
        assertEquals(key, reply.key());
        assertEquals(null, reply.payload());
    }

    @Test
    void otherPacketsNeedNoReply() {
        assertTrue(RequiredReplies.replyTo(new ClientboundSetHealthPacket(20.0F, 20, 5.0F)).isEmpty());
    }
}
