package lt.tsx.hlr.render.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.blockentity.BlockEntityWithBoundingBoxRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockEntityWithBoundingBoxRenderer.class)
abstract class BlockEntityWithBoundingBoxRendererMixin {
    @Redirect(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;canUseGameMasterBlocks()Z"))
    private static boolean canViewerUseGameMasterBlocks(LocalPlayer viewer) {
        return viewer != null && viewer.canUseGameMasterBlocks();
    }

    @Redirect(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
    private static boolean isViewerSpectator(LocalPlayer viewer) {
        return viewer != null && viewer.isSpectator();
    }
}
