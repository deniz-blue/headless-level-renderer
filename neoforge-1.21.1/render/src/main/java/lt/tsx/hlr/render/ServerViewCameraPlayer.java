package lt.tsx.hlr.render;

import com.mojang.authlib.GameProfile;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class ServerViewCameraPlayer extends LocalPlayer {
    // LocalPlayer's constructor needs a connection, which a server does not have.
    private ServerViewCameraPlayer() {
        super(null, null, null, null, null, false, false);
    }

    static ServerViewCameraPlayer in(ServerLevel level, ServerViewClientLevel clientLevel) {
        Player body = new Player(level, BlockPos.ZERO, 0, new GameProfile(Util.NIL_UUID, "camera")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        ServerViewCameraPlayer player = UnsafeAllocation.withoutConstructor(ServerViewCameraPlayer.class);
        ServerViewPlayer.PLAYER_FIELDS.copy(body, player);
        player.minecraft = Minecraft.getInstance();
        player.clientLevel = clientLevel;
        player.input = new Input();
        player.deltaMovementOnPreviousTick = Vec3.ZERO;
        return player;
    }

    @Override
    protected @Nullable PlayerInfo getPlayerInfo() {
        return null;
    }
}
