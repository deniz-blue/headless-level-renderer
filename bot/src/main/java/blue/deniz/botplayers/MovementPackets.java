package blue.deniz.botplayers;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerGamePacketListener;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.server.level.ServerPlayer;

final class MovementPackets {
    private MovementPackets() {
    }

    static List<Packet<ServerGamePacketListener>> between(MovementInput previous, MovementInput next, ServerPlayer player) {
        List<Packet<ServerGamePacketListener>> packets = new ArrayList<>(3);
        if (next.looksDifferentFrom(previous)) packets.add(new ServerboundMovePlayerPacket.Rot(next.yaw(), next.pitch(), player.onGround()));
        if (next.sprint() != previous.sprint()) packets.add(new ServerboundPlayerCommandPacket(player, next.sprint() ? Action.START_SPRINTING : Action.STOP_SPRINTING));
        if (next.sneak() != previous.sneak()) packets.add(new ServerboundPlayerCommandPacket(player, next.sneak() ? Action.PRESS_SHIFT_KEY : Action.RELEASE_SHIFT_KEY));
        return packets;
    }
}
