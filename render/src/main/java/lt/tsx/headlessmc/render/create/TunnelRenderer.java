package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.logistics.FlapStuffs;
import com.simibubi.create.content.logistics.tunnel.BeltTunnelBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.createmod.catnip.animation.LerpedFloat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;

record TunnelRenderer() implements BlockEntityRenderer<BeltTunnelBlockEntity> {
    @Override
    public void render(BeltTunnelBlockEntity tunnel, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (tunnel.getLevel() == null) return;
        FaceShading shading = FaceShading.of(tunnel.getLevel());
        for (Direction side : Direction.values()) {
            LerpedFloat swing = tunnel.flaps.get(side);
            if (swing == null) continue;
            Flaps.draw(
                PartialModels.get(PartialModels.BELT_TUNNEL_FLAP), tunnel.getBlockState(), side, FlapStuffs.TUNNEL_PIVOT, swing.getValue(partialTick), 0.0F,
                pose, buffers, shading, light
            );
        }
    }
}
