package lt.tsx.headlessmc.render.mixin.create;

import lt.tsx.headlessmc.render.LevelView;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// catnip's ShadeSeparatingSuperByteBuffer bakes its shade from RenderSystem's light directions, which are global render state.
@Mixin(ShadeSeparatingSuperByteBuffer.class)
abstract class ShadeSeparatingSuperByteBufferMixin {
    @Redirect(
        method = "renderInto",
        at = @At(value = "INVOKE", target = "Lnet/createmod/ponder/mixin/client/accessor/RenderSystemAccessor;catnip$getShaderLightDirections()[Lorg/joml/Vector3f;")
    )
    private Vector3f[] headlessmc$viewLightDirections() {
        return LevelView.serverEntitiesLightDirections();
    }
}
