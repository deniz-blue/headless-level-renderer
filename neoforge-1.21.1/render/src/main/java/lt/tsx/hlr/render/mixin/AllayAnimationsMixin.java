package lt.tsx.hlr.render.mixin;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.allay.Allay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Allay.class)
public abstract class AllayAnimationsMixin {
    @Shadow private float dancingAnimationTicks;
    @Shadow private float spinningAnimationTicks;
    @Shadow private float spinningAnimationTicks0;
    @Shadow private float holdingItemAnimationTicks;
    @Shadow private float holdingItemAnimationTicks0;

    @Inject(method = "tick", at = @At("TAIL"))
    private void hlr$advanceAnimationsOnServersToo(CallbackInfo callback) {
        Allay allay = (Allay) (Object) this;
        holdingItemAnimationTicks0 = holdingItemAnimationTicks;
        holdingItemAnimationTicks = Mth.clamp(holdingItemAnimationTicks + (allay.hasItemInHand() ? 1.0F : -1.0F), 0.0F, 5.0F);
        if (allay.isDancing()) {
            dancingAnimationTicks++;
            spinningAnimationTicks0 = spinningAnimationTicks;
            spinningAnimationTicks = Mth.clamp(spinningAnimationTicks + (allay.isSpinning() ? 1.0F : -1.0F), 0.0F, 15.0F);
        } else {
            dancingAnimationTicks = 0.0F;
            spinningAnimationTicks = 0.0F;
            spinningAnimationTicks0 = 0.0F;
        }
    }
}
