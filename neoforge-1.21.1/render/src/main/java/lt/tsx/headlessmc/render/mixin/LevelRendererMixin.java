package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void markViewSection(int sectionX, int sectionY, int sectionZ, boolean important, CallbackInfo callback) {
        if (level != null) LevelViews.sectionChanged(level, sectionX, sectionY, sectionZ);
    }
}
