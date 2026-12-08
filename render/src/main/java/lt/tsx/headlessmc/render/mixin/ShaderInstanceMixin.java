package lt.tsx.headlessmc.render.mixin;

import com.mojang.blaze3d.platform.Window;
import lt.tsx.headlessmc.render.LevelCameraRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ShaderInstance.class)
abstract class ShaderInstanceMixin {
    @Redirect(method = "setDefaultUniforms", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I"))
    private int headlessmc$viewWidth(Window window) {
        return LevelCameraRenderer.screenWidth(window);
    }

    @Redirect(method = "setDefaultUniforms", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getHeight()I"))
    private int headlessmc$viewHeight(Window window) {
        return LevelCameraRenderer.screenHeight(window);
    }
}
