package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Shulker.class)
public abstract class ShulkerAnimationsMixin {
    @Redirect(method = {"setPos", "stopRiding"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z"))
    private boolean hlr$rememberWhereTeleportSlideStartsOnServersToo(Level level) {
        return true;
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z", ordinal = 1))
    private boolean hlr$advanceTeleportSlideOnServersToo(Level level) {
        return true;
    }
}
