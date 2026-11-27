package blue.deniz.botplayers.mixin;

import blue.deniz.botplayers.BotPhysicsHook;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;doTick()V"))
    private void runBotPhysicsWithItsInput(ServerPlayer player, Operation<Void> vanillaPhysics) {
        if (BotPhysicsHook.isBot(player)) BotPhysicsHook.tickBotPhysics(player, () -> vanillaPhysics.call(player));
        else vanillaPhysics.call(player);
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;absMoveTo(DDDFF)V"))
    private boolean keepBotPositionAfterPhysics(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        return !BotPhysicsHook.isBot(player);
    }
}
