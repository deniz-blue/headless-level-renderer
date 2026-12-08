package lt.tsx.headlessmc.render.mixin.create;

import com.simibubi.create.foundation.data.CreateRegistrate;
import java.util.function.Supplier;
import net.createmod.catnip.platform.services.PlatformHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CreateRegistrate.class)
abstract class CreateRegistrateMixin {
    @Redirect(
        method = "*",
        at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/platform/services/PlatformHelper;executeOnClientOnly(Ljava/util/function/Supplier;)V")
    )
    private static void headlessmc$registerModelSwaps(PlatformHelper platform, Supplier<Runnable> registration) {
        registration.get().run();
    }
}
