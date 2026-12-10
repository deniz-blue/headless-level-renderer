package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PolarBear.class)
public abstract class PolarBearAnimationsMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z", ordinal = 0))
    private boolean hlr$advanceAnimationsOnServersToo(Level level) {
        return true;
    }

    @Redirect(method = "getDefaultDimensions", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/animal/polarbear/PolarBear;clientSideStandAnimation:F"))
    private float hlr$keepServerHitboxWhileStanding(PolarBear bear) {
        return 0.0F;
    }
}
