package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.gauge.GaugeBlock;
import com.simibubi.create.content.kinetics.gauge.GaugeBlockEntity;
import com.simibubi.create.content.kinetics.gauge.SpeedGaugeBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

// Create's GaugeRenderer: on each side GaugeBlock shows a face, the dial turned a quarter turn per unit of dial state, and the head over it.
record GaugeRenderer(KineticPartRenderer shaft) implements BlockEntityRenderer<GaugeBlockEntity> {
    private static final float DIAL_PIVOT = 0.359375F;

    @Override
    public void render(GaugeBlockEntity gauge, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        shaft.render(gauge, partialTick, pose, buffers, light, overlay);
        if (gauge.getLevel() == null || !(gauge.getBlockState().getBlock() instanceof GaugeBlock block)) return;
        BlockState state = gauge.getBlockState();
        FaceShading shading = FaceShading.of(gauge.getLevel());
        BakedModel head = PartialModels.get(gauge instanceof SpeedGaugeBlockEntity ? PartialModels.GAUGE_HEAD_SPEED : PartialModels.GAUGE_HEAD_STRESS);
        BakedModel dial = PartialModels.get(PartialModels.GAUGE_DIAL);
        float dialState = Mth.lerp(partialTick, gauge.prevDialState, gauge.dialState);
        for (Direction face : Direction.values()) {
            if (!block.shouldRenderHeadOnFace(gauge.getLevel(), gauge.getBlockPos(), state, face)) continue;
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.mulPose(Axis.YP.rotationDegrees(-face.toYRot() - 90.0F));
            pose.translate(-0.5F, -0.5F, -0.5F);
            ShadedModels.draw(head, state, pose.last(), buffers, shading, light);
            pose.translate(0.0F, DIAL_PIVOT, DIAL_PIVOT);
            pose.mulPose(Axis.XP.rotationDegrees(-90.0F * dialState));
            pose.translate(0.0F, -DIAL_PIVOT, -DIAL_PIVOT);
            ShadedModels.draw(dial, state, pose.last(), buffers, shading, light);
            pose.popPose();
        }
    }
}
