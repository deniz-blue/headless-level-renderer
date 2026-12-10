package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.monster.illager.Illusioner;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Illusioner.class)
public abstract class IllusionerAnimationsMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z"))
    private boolean hlr$advanceAnimationsOnServersToo(Level level) {
        return true;
    }
}
