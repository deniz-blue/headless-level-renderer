package lt.tsx.headlessmc.render.mixin.create;

import java.util.function.Supplier;
import net.createmod.catnip.platform.services.PlatformHelper;
import net.createmod.catnip.render.SpriteShifter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SpriteShifter.class)
abstract class SpriteShifterMixin {
    @Redirect(
        method = "get",
        at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/platform/services/PlatformHelper;executeOnClientOnly(Ljava/util/function/Supplier;)V")
    )
    private static void headlessmc$recordShift(PlatformHelper platform, Supplier<Runnable> record) {
        record.get().run();
    }
}
