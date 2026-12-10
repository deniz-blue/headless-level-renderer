package lt.tsx.hlr.render;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

final class ServerViewPlayer extends AbstractClientPlayer {
    private static final List<Field> FIELDS_SHARED_WITH_SERVER_PLAYERS = Stream.of(Entity.class, LivingEntity.class, Player.class)
        .flatMap(type -> Arrays.stream(type.getDeclaredFields()))
        .filter(field -> !Modifier.isStatic(field.getModifiers()))
        .peek(field -> field.setAccessible(true))
        .toList();

    private ServerPlayer original;

    // The client player's constructor needs a ClientLevel, which a server does not have, so copyOf never runs this.
    private ServerViewPlayer() {
        super(null, null);
    }

    static ServerViewPlayer copyOf(ServerPlayer player) {
        ServerViewPlayer copy = UnsafeAllocation.withoutConstructor(ServerViewPlayer.class);
        for (Field field : FIELDS_SHARED_WITH_SERVER_PLAYERS) {
            try {
                field.set(copy, field.get(player));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("could not copy " + field + " of " + player, e);
            }
        }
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
