package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.logistics.FlapStuffs;
import com.simibubi.create.content.logistics.funnel.AbstractFunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.BlockState;

// Create's FunnelRenderer: the flaps of a sideways funnel. How far they swing is FunnelBlockEntity.flap, which is package-private, so they hang still.
record FunnelRenderer() implements BlockEntityRenderer<FunnelBlockEntity> {
    @Override
    public void render(FunnelBlockEntity funnel, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (funnel.getLevel() == null || !funnel.hasFlap()) return;
        BlockState state = funnel.getBlockState();
        var flap = PartialModels.get(state.getBlock() instanceof FunnelBlock ? PartialModels.FUNNEL_FLAP : PartialModels.BELT_FUNNEL_FLAP);
        Flaps.draw(
            flap, state, AbstractFunnelBlock.getFunnelFacing(state), FlapStuffs.FUNNEL_PIVOT, 0.0F, -funnel.getFlapOffset(), pose, buffers,
            FaceShading.of(funnel.getLevel()), light
        );
    }
}
