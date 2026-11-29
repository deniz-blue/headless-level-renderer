package lt.tsx.headlessmc.render.mixin.create;

import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// SafeBlockEntityRenderer.shouldCullItem tests items against the client LevelRenderer's frustum, and a dedicated server has no LevelRenderer.
@Mixin(SafeBlockEntityRenderer.class)
abstract class SafeBlockEntityRendererMixin {
    @Inject(method = "shouldCullItem", at = @At("HEAD"), cancellable = true)
    private void headlessmc$keepItems(Vec3 itemPosition, Level level, CallbackInfoReturnable<Boolean> cull) {
        cull.setReturnValue(false);
    }
}
