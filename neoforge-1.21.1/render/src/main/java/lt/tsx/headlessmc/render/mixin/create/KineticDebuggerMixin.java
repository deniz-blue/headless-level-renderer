package lt.tsx.headlessmc.render.mixin.create;

import com.simibubi.create.content.kinetics.KineticDebugger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// KineticDebugger.isActive reads Minecraft's debug screen, and a dedicated server has no Gui.
@Mixin(KineticDebugger.class)
abstract class KineticDebuggerMixin {
    @Inject(method = "isActive", at = @At("HEAD"), cancellable = true)
    private static void headlessmc$inactiveOnServer(CallbackInfoReturnable<Boolean> active) {
        active.setReturnValue(false);
    }
}
