package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.LevelViewDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.lib.util.ShadersModHelper", remap = false)
abstract class FlywheelShadersModHelperMixin {
    @Inject(method = "isShaderPackInUse", at = @At("HEAD"), cancellable = true)
    private static void headlessmc$noShaderPackForLevelViews(CallbackInfoReturnable<Boolean> inUse) {
        if (LevelViewDrawing.isRunningOnThisThread()) inUse.setReturnValue(false);
    }
}
