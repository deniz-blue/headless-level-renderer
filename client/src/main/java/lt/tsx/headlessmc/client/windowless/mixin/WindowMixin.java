package lt.tsx.headlessmc.client.windowless.mixin;

import com.mojang.blaze3d.platform.Window;
import lt.tsx.headlessmc.render.SurfacelessGlContext;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Window.class)
abstract class WindowMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V"))
    private void createWindowWithoutContext(int hint, int value) {
        GLFW.glfwWindowHint(hint, hint == GLFW.GLFW_CLIENT_API ? GLFW.GLFW_NO_API : value);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwMakeContextCurrent(J)V"))
    private void makeSurfacelessContextCurrent(long window) {
        SurfacelessGlContext.makeCurrentOnThisThread();
    }

    @Redirect(method = "updateVsync", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwSwapInterval(I)V"))
    private void skipSwapInterval(int interval) {
    }
}
