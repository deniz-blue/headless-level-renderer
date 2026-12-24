package lt.tsx.hlr.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

final class ServerViewPlayer extends AbstractClientPlayer {
    static final InstanceFields PLAYER_FIELDS = InstanceFields.declaredBy(Entity.class, LivingEntity.class, Player.class);

    private ServerPlayer original;

    // The client player's constructor needs a ClientLevel, which a server does not have, so copyOf never runs this.
    private ServerViewPlayer() {
        super(null, null);
    }

    static ServerViewPlayer copyOf(ServerPlayer player) {
        ServerViewPlayer copy = UnsafeAllocation.withoutConstructor(ServerViewPlayer.class);
        PLAYER_FIELDS.copy(player, copy);
        copy.original = player;
        copy.deltaMovementOnPreviousTick = player.getDeltaMovement();
        return copy;
    }

    @Override
    public boolean isSpectator() {
        return original.isSpectator();
    }

    @Override
    public boolean isCreative() {
        return original.isCreative();
    }

    @Override
    public PlayerSkin getSkin() {
        return Minecraft.getInstance().getSkinManager().getInsecureSkin(getGameProfile());
    }
}
