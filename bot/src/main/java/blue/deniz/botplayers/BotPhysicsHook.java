package blue.deniz.botplayers;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public final class BotPhysicsHook {
    private BotPhysicsHook() {
    }

    public static boolean isBot(ServerPlayer player) {
        return BotPlayers.find(player).isPresent();
    }

    public static void tickBotPhysics(ServerPlayer player, Runnable vanillaPhysics) {
        if (!player.server.tickRateManager().runsNormally()) return;
        BotPlayers.find(player).ifPresent(bot -> MovementStep.apply(player, bot.movement()));
        Vec3 start = player.position();
        vanillaPhysics.run();
        Vec3 moved = player.position().subtract(start);
        if (ignoresMovePackets(player)) return;
        if (moved.lengthSqr() > 0.0) player.serverLevel().getChunkSource().move(player);
        if (!player.isPassenger()) applyAcceptedMove(player, moved);
    }

    private static boolean ignoresMovePackets(ServerPlayer player) {
        return player.wonGame || player.connection.awaitingPositionFromClient != null;
    }

    private static void applyAcceptedMove(ServerPlayer player, Vec3 moved) {
        // ServerPlayer.checkFallDamage is empty: vanilla applies fall damage from the client's move packet.
        player.doCheckFallDamage(moved.x, moved.y, moved.z, player.onGround());
        player.setKnownMovement(moved);
        if (moved.y > 0.0) player.resetFallDistance();
        if (endsImpulse(player)) player.tryResetCurrentImpulseContext();
    }

    private static boolean endsImpulse(ServerPlayer player) {
        return player.onGround()
            || player.hasLandedInLiquid()
            || player.onClimbable()
            || player.isSpectator()
            || player.isFallFlying()
            || player.isAutoSpinAttack();
    }
}
