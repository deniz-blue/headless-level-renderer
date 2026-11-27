package blue.deniz.botplayers;

import net.minecraft.server.level.ServerPlayer;

final class MovementStep {
    private MovementStep() {
    }

    static void apply(ServerPlayer player, MovementInput input) {
        player.xxa = input.strafeLeft();
        player.zza = input.forward();
        player.setJumping(input.jump());
    }
}
