package lt.tsx.headlessmc.render.mixin;

import com.mojang.blaze3d.platform.Window;
import lt.tsx.headlessmc.render.LevelCameraRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.renderer.RenderStateShard$LineStateShard")
abstract class LineStateShardMixin {
    @Redirect(method = "lambda$new$0", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I"))
    private static int headlessmc$viewWidth(Window window) {
        return LevelCameraRenderer.screenWidth(window);
    }
}
