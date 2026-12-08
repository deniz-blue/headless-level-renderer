package lt.tsx.headlessmc.render.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
    @Redirect(
        method = {
            "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z"
        },
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isInvisibleTo(Lnet/minecraft/world/entity/player/Player;)Z"),
        require = 2
    )
    private boolean isInvisibleToViewer(LivingEntity entity, Player viewer) {
        return viewer == null ? entity.isInvisible() : entity.isInvisibleTo(viewer);
    }

    @Redirect(
        method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getTeam()Lnet/minecraft/world/scores/PlayerTeam;")
    )
    private PlayerTeam viewerTeam(LocalPlayer viewer) {
        return viewer == null ? null : viewer.getTeam();
    }
}
