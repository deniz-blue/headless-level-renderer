package lt.tsx.headlessmc.render.mixin.create;

import lt.tsx.headlessmc.render.MinecraftLevelCamera;
import net.createmod.catnip.animation.AnimationTickHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AnimationTickHolder.class)
abstract class AnimationTickHolderMixin {
    @Inject(method = "getPartialTicks()F", at = @At("HEAD"), cancellable = true)
    private static void headlessmc$serverViewPartialTick(CallbackInfoReturnable<Float> partialTick) {
        partialTick.setReturnValue(MinecraftLevelCamera.serverEntitiesPartialTick());
    }
}
