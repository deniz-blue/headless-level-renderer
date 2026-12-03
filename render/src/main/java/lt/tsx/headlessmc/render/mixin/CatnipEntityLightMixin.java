package lt.tsx.headlessmc.render.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import lt.tsx.headlessmc.render.LevelViewDrawing;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// catnip's ShadeSeparatingSuperByteBuffer bakes its shade from RenderSystem's light directions, which are global render state.
@Pseudo
@Mixin(targets = "net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer", remap = false)
abstract class CatnipEntityLightMixin {
    @WrapOperation(
        method = "renderInto",
        at = @At(value = "INVOKE", target = "Lnet/createmod/ponder/mixin/client/accessor/RenderSystemAccessor;catnip$getShaderLightDirections()[Lorg/joml/Vector3f;")
    )
    private Vector3f[] headlessmc$levelViewLightDirections(Operation<Vector3f[]> global) {
        Vector3f[] ofViewedLevel = LevelViewDrawing.entityLightDirectionsOnThisThread();
        return ofViewedLevel == null ? global.call() : ofViewedLevel;
    }
}
