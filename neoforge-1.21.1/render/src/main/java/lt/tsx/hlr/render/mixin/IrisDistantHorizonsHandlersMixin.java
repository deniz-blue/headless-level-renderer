package lt.tsx.hlr.render.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Optional;
import lt.tsx.hlr.render.LevelViewDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.compat.dh.LodRendererEvents", remap = false)
abstract class IrisDistantHorizonsHandlersMixin {
    @ModifyExpressionValue(
        method = "getInstance",
        at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/PipelineManager;getPipeline()Ljava/util/Optional;")
    )
    private static Optional<?> hlr$noShaderPipelineForLevelViews(Optional<?> pipeline) {
        return LevelViewDrawing.isRunningOnThisThread() ? Optional.empty() : pipeline;
    }
}
