package lt.tsx.hlr.render.mixin;

import lt.tsx.hlr.render.LevelViewDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings", remap = false)
abstract class IrisWorldRenderingSettingsMixin {
    @Inject(method = "shouldDisableDirectionalShading", at = @At("HEAD"), cancellable = true)
    private void hlr$shadeFacesInLevelViews(CallbackInfoReturnable<Boolean> disable) {
        if (LevelViewDrawing.isRunningOnThisThread()) disable.setReturnValue(false);
    }

    @Inject(method = "shouldUseSeparateAo", at = @At("HEAD"), cancellable = true)
    private void hlr$bakeShadeIntoLevelViewColors(CallbackInfoReturnable<Boolean> separate) {
        if (LevelViewDrawing.isRunningOnThisThread()) separate.setReturnValue(false);
    }

    @Inject(method = "getAmbientOcclusionLevel", at = @At("HEAD"), cancellable = true)
    private void hlr$fullAmbientOcclusionInLevelViews(CallbackInfoReturnable<Float> level) {
        if (LevelViewDrawing.isRunningOnThisThread()) level.setReturnValue(1.0F);
    }
}
