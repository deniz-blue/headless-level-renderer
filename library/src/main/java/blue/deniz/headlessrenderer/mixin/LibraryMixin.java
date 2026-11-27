package blue.deniz.headlessrenderer.mixin;

import blue.deniz.headlessrenderer.SoundCapture;
import com.mojang.blaze3d.audio.Library;
import java.nio.IntBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Library.class)
abstract class LibraryMixin {
    @Inject(method = "getDefaultDeviceName", at = @At("HEAD"), cancellable = true)
    private static void skipDeviceEnumeration(CallbackInfoReturnable<String> result) {
        result.setReturnValue(null);
    }

    @Inject(method = "openDeviceOrFallback", at = @At("HEAD"), cancellable = true)
    private static void openSoundCaptureDevice(String deviceName, CallbackInfoReturnable<Long> result) {
        result.setReturnValue(SoundCapture.loopbackDevice());
    }

    @Inject(method = "setHrtf", at = @At("HEAD"), cancellable = true)
    private void skipDeviceReset(boolean enableHrtf, CallbackInfo callback) {
        callback.cancel();
    }

    @Redirect(method = "init", at = @At(value = "INVOKE", target = "Lorg/lwjgl/openal/ALC10;alcCreateContext(JLjava/nio/IntBuffer;)J"))
    private long createSoundCaptureContext(long device, IntBuffer attributes) {
        return SoundCapture.createLoopbackContext();
    }

    @Redirect(method = "cleanup", at = @At(value = "INVOKE", target = "Lorg/lwjgl/openal/ALC10;alcCloseDevice(J)Z"))
    private boolean leaveDeviceToSoundCapture(long device) {
        return true;
    }
}
