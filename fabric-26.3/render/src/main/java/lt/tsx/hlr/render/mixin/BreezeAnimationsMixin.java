package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Breeze.class)
public abstract class BreezeAnimationsMixin {
    @Redirect(method = "onSyncedDataUpdated", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z"))
    private boolean hlr$startPoseAnimationsOnServersToo(Level level) {
        return true;
    }
}
