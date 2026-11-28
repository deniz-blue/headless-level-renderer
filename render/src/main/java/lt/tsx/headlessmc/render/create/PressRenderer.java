package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's MechanicalPressRenderer: the shaft, and the head lowered as far as the press is pressing.
record PressRenderer(KineticPartRenderer shaft) implements BlockEntityRenderer<MechanicalPressBlockEntity> {
    @Override
    public void render(MechanicalPressBlockEntity press, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        shaft.render(press, partialTick, pose, buffers, light, overlay);
        if (press.getLevel() == null) return;
        BlockState state = press.getBlockState();
        PressingBehaviour pressing = press.getPressingBehaviour();
        pose.pushPose();
        pose.translate(0.0F, -pressing.getRenderedHeadOffset(partialTick) * pressing.mode.headOffset, 0.0F);
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.faceTowards(pose, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.PRESS_HEAD), state, pose.last(), buffers, FaceShading.of(press.getLevel()), light);
        pose.popPose();
    }
}
