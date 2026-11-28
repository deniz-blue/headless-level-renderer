package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's BearingRenderer: the shaft, and the top plate turned with the contraption.
record BearingRenderer<T extends KineticBlockEntity & IBearingBlockEntity>(KineticPartRenderer shaft) implements BlockEntityRenderer<T> {
    @Override
    public void render(T bearing, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        shaft.render(bearing, partialTick, pose, buffers, light, overlay);
        if (bearing.getLevel() == null) return;
        BlockState state = bearing.getBlockState();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(KineticTransforms.axisRotation(facing.getAxis()).rotationDegrees(bearing.getInterpolatedAngle(partialTick - 1.0F)));
        if (facing.getAxis().isHorizontal()) pose.mulPose(Axis.YP.rotationDegrees(KineticTransforms.horizontalAngle(facing.getOpposite())));
        pose.mulPose(Axis.XP.rotationDegrees(-90.0F - verticalAngle(facing)));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(
            PartialModels.get(bearing.isWoodenTop() ? PartialModels.BEARING_TOP_WOODEN : PartialModels.BEARING_TOP), state, pose.last(), buffers,
            FaceShading.of(bearing.getLevel()), light
        );
        pose.popPose();
    }

    private static float verticalAngle(Direction facing) {
        return facing == Direction.UP ? -90.0F : facing == Direction.DOWN ? 90.0F : 0.0F;
    }
}
