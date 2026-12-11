package lt.tsx.hlr.render.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class WalkAnimationOnServerMixin extends Entity {
    @Unique
    private @Nullable Vec3 hlr$positionAtLastWalkAnimation;

    private WalkAnimationOnServerMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Shadow
    public abstract void calculateEntityAnimation(boolean useY);

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void hlr$swingLimbsOnServersToo(CallbackInfo callback) {
        calculateEntityAnimation(omnidirectionalAirMover());
    }

    // ServerGamePacketListenerImpl.tick overwrites a player's old position with the current one right before ticking them.
    @ModifyArg(method = "calculateEntityAnimation", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;updateWalkAnimation(F)V"))
    private float hlr$distanceWalkedByServerPlayer(float distance) {
        if (!((Object) this instanceof ServerPlayer)) return distance;
        Vec3 last = hlr$positionAtLastWalkAnimation;
        hlr$positionAtLastWalkAnimation = position();
        return last == null ? distance : (float) Math.hypot(getX() - last.x, getZ() - last.z);
    }
}
