package lt.tsx.hlr.render.mixin;

import lt.tsx.hlr.render.LevelViewDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisShaderPackMixin {
    @Inject(method = "isPackInUseQuick", at = @At("HEAD"), cancellable = true)
    private static void hlr$noPackForLevelViews(CallbackInfoReturnable<Boolean> inUse) {
        if (LevelViewDrawing.isRunningOnThisThread()) inUse.setReturnValue(false);
    }
}
