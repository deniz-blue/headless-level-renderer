package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Create's MechanicalMixerRenderer: the cog turning with the shaft, and the pole and whisk lowered into the basin, the whisk turning at its own speed.
record MixerRenderer() implements BlockEntityRenderer<MechanicalMixerBlockEntity> {
    @Override
    public void render(MechanicalMixerBlockEntity mixer, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (mixer.getLevel() == null) return;
        BlockState state = mixer.getBlockState();
        FaceShading shading = FaceShading.of(mixer.getLevel());
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, mixer, Direction.Axis.Y, partialTick, KineticTransforms.startingAngle(state, Direction.Axis.Y, mixer.getBlockPos()));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.SHAFTLESS_COGWHEEL), state, pose.last(), buffers, shading, light);
        pose.popPose();

        float headOffset = mixer.getRenderedHeadOffset(partialTick);
        float time = mixer.getLevel().getGameTime() + partialTick;
        float headDegrees = time * mixer.getRenderedHeadRotationSpeed(partialTick) * 0.6F % 360.0F;
        pose.pushPose();
        pose.translate(0.0F, -headOffset, 0.0F);
        ShadedModels.draw(PartialModels.get(PartialModels.MIXER_POLE), state, pose.last(), buffers, shading, light);
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(headDegrees));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.MIXER_HEAD), state, pose.last(), buffers, shading, light);
        pose.popPose();
    }
}
