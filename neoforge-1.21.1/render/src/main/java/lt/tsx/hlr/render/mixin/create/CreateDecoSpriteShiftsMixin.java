package lt.tsx.hlr.render.mixin.create;

import net.createmod.catnip.platform.Env;
import net.createmod.catnip.platform.services.PlatformHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.github.talrey.createdeco.connected.SpriteShifts", remap = false)
abstract class CreateDecoSpriteShiftsMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/platform/services/PlatformHelper;getEnv()Lnet/createmod/catnip/platform/Env;"))
    private static Env hlr$clientEnvironment(PlatformHelper platform) {
        return Env.CLIENT;
    }
}
