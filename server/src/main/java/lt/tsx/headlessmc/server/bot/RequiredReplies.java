package lt.tsx.headlessmc.server.bot;

import java.util.Optional;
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
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;

final class RequiredReplies {
    static final float DESIRED_CHUNKS_PER_TICK = 64.0F;

    private RequiredReplies() {
    }

    static Optional<Packet<?>> replyTo(Packet<?> clientbound) {
        return Optional.ofNullable(switch (clientbound) {
            case ClientboundKeepAlivePacket keepAlive -> new ServerboundKeepAlivePacket(keepAlive.getId());
            case ClientboundPingPacket ping -> new ServerboundPongPacket(ping.getId());
            case ClientboundSelectKnownPacks known -> new ServerboundSelectKnownPacks(known.knownPacks());
            case ClientboundFinishConfigurationPacket finish -> ServerboundFinishConfigurationPacket.INSTANCE;
            case ClientboundPlayerPositionPacket teleport -> new ServerboundAcceptTeleportationPacket(teleport.getId());
            case ClientboundChunkBatchFinishedPacket batch -> new ServerboundChunkBatchReceivedPacket(DESIRED_CHUNKS_PER_TICK);
            case ClientboundResourcePackPushPacket pack -> new ServerboundResourcePackPacket(pack.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED);
            case ClientboundCookieRequestPacket cookie -> new ServerboundCookieResponsePacket(cookie.key(), null);
            default -> null;
        });
    }
}
