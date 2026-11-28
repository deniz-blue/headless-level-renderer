package lt.tsx.headlessmc.render.mixin;

import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Ponder's RenderSystemAccessor is a client mixin, so a dedicated server never applies it.
@Pseudo
@Mixin(targets = "net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer")
abstract class PonderLightDirectionsMixin {
    @Unique
    private static final Vector3f[] HEADLESSMC$LEVEL_LIGHT_DIRECTIONS = {
        new Vector3f(0.2F, 1.0F, -0.7F).normalize(), new Vector3f(-0.2F, 1.0F, 0.7F).normalize()
    };

    @Redirect(
        method = "renderInto",
        at = @At(value = "INVOKE", target = "Lnet/createmod/ponder/mixin/client/accessor/RenderSystemAccessor;catnip$getShaderLightDirections()[Lorg/joml/Vector3f;")
    )
    private Vector3f[] headlessmc$shaderLightDirections() {
        return HEADLESSMC$LEVEL_LIGHT_DIRECTIONS;
    }
}
