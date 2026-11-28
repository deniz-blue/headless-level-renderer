package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's SawRenderer: a blade model for each way the saw can turn, and its shaft, which a saw facing sideways takes in from the back.
record SawRenderer(KineticPartRenderer shaft) implements BlockEntityRenderer<KineticBlockEntity> {
    @Override
    public void render(KineticBlockEntity saw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (saw.getLevel() == null) return;
        BlockState state = saw.getBlockState();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        FaceShading shading = FaceShading.of(saw.getLevel());
        boolean horizontal = facing.getAxis().isHorizontal();
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        if (!horizontal && state.getValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE)) pose.mulPose(Axis.YP.rotationDegrees(90.0F));
        KineticTransforms.faceTowards(pose, facing);
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(blade(horizontal, saw.getSpeed())), state, pose.last(), buffers, shading, light);
        pose.popPose();

        Direction.Axis axis = KineticTransforms.rotationAxis(state);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, saw, axis, partialTick, KineticTransforms.startingAngle(state, axis, saw.getBlockPos()));
        BlockState modelState = state;
        BakedModel model;
        if (horizontal) {
            KineticTransforms.faceTowards(pose, facing.getOpposite());
            model = PartialModels.get(PartialModels.SHAFT_HALF);
        } else {
            modelState = shaft.shaft().defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
            model = Minecraft.getInstance().getBlockRenderer().getBlockModel(modelState);
        }
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(model, modelState, pose.last(), buffers, shading, light);
        pose.popPose();
    }

    private static ModelResourceLocation blade(boolean horizontal, float speed) {
        if (horizontal) {
            return speed > 0.0F ? PartialModels.SAW_BLADE_HORIZONTAL_ACTIVE : speed < 0.0F ? PartialModels.SAW_BLADE_HORIZONTAL_REVERSED : PartialModels.SAW_BLADE_HORIZONTAL_INACTIVE;
        }
        return speed > 0.0F ? PartialModels.SAW_BLADE_VERTICAL_ACTIVE : speed < 0.0F ? PartialModels.SAW_BLADE_VERTICAL_REVERSED : PartialModels.SAW_BLADE_VERTICAL_INACTIVE;
    }
}
