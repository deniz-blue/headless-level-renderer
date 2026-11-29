package lt.tsx.headlessmc.render.mixin.create;

import com.simibubi.create.foundation.block.connected.CTSpriteShifter;
import net.createmod.catnip.platform.Env;
import net.createmod.catnip.platform.services.PlatformHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CTSpriteShifter.class)
abstract class CTSpriteShifterMixin {
    @Redirect(method = "getCT", at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/platform/services/PlatformHelper;getEnv()Lnet/createmod/catnip/platform/Env;"))
    private static Env headlessmc$clientEnvironment(PlatformHelper platform) {
        return Env.CLIENT;
    }
}
