package blue.deniz.headlessrenderer.mixin;

import blue.deniz.headlessrenderer.SoundCapture;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @Inject(method = "loadLibrary", at = @At("HEAD"), cancellable = true)
    private void startOnlyIntoSoundCapture(CallbackInfo callback) {
        if (!SoundCapture.isStarted()) callback.cancel();
    }

    @Inject(method = "shouldChangeDevice", at = @At("HEAD"), cancellable = true)
    private void neverChangeDevice(CallbackInfoReturnable<Boolean> result) {
        result.setReturnValue(false);
    }
}
