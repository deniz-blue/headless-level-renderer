package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class WalkAnimationOnServerMixin extends Entity {
    private WalkAnimationOnServerMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Shadow
    public abstract void calculateEntityAnimation(boolean useY);

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void hlr$swingLimbsOnServersToo(CallbackInfo callback) {
        calculateEntityAnimation(omnidirectionalAirMover());
    }
}
