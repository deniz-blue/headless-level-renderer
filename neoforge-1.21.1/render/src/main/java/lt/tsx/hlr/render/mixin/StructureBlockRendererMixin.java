package lt.tsx.hlr.render.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.blockentity.StructureBlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(StructureBlockRenderer.class)
abstract class StructureBlockRendererMixin {
    private static final String RENDER = "render(Lnet/minecraft/world/level/block/entity/StructureBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V";

    @Redirect(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;canUseGameMasterBlocks()Z"))
    private boolean canViewerUseGameMasterBlocks(LocalPlayer viewer) {
        return viewer != null && viewer.canUseGameMasterBlocks();
    }

    @Redirect(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
    private boolean isViewerSpectator(LocalPlayer viewer) {
        return viewer != null && viewer.isSpectator();
    }
}
