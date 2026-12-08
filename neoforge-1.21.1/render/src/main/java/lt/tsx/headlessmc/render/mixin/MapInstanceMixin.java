package lt.tsx.headlessmc.render.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.MapRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MapRenderer.MapInstance.class)
abstract class MapInstanceMixin {
    @Shadow
    private void updateTexture() {
        throw new AssertionError();
    }

    @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/MapRenderer$MapInstance;updateTexture()V"))
    private void headlessmc$updateTextureOnRenderThread(MapRenderer.MapInstance instance) {
        if (RenderSystem.isOnRenderThread()) updateTexture();
        else RenderSystem.recordRenderCall(this::updateTexture);
    }
}
