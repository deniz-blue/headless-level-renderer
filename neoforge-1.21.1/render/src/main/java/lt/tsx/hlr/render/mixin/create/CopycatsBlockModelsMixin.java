package lt.tsx.hlr.render.mixin.create;

import com.tterrag.registrate.util.nullness.NonNullConsumer;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.copycatsplus.copycats.CCBlocks", remap = false)
abstract class CopycatsBlockModelsMixin {
    @Inject(method = "onClient", at = @At("HEAD"), cancellable = true)
    private static void hlr$registerModelSwaps(Supplier<NonNullConsumer<?>> registration, CallbackInfoReturnable<NonNullConsumer<?>> callback) {
        callback.setReturnValue(registration.get());
    }
}
