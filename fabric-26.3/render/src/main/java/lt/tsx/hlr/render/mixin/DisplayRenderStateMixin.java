package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Display.class)
public abstract class DisplayRenderStateMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isClientSide()Z"))
    private boolean hlr$buildRenderStateOnServersToo(Level level) {
        return true;
    }
}
