package lt.tsx.hlr.render.mixin.create;

import com.simibubi.create.content.trains.bogey.BogeyStyle;
import java.util.function.Supplier;
import net.createmod.catnip.platform.services.PlatformHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({BogeyStyle.class, BogeyStyle.Builder.class})
abstract class BogeyStyleMixin {
    @Redirect(
        method = {"<init>", "size"},
        at = @At(value = "INVOKE", target = "Lnet/createmod/catnip/platform/services/PlatformHelper;executeOnClientOnly(Ljava/util/function/Supplier;)V")
    )
    private void hlr$registerSizeRenderers(PlatformHelper platform, Supplier<Runnable> registration) {
        registration.get().run();
    }
}
