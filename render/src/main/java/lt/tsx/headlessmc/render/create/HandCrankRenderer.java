package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's HandCrankRenderer: the crank turning with the network, and the handle at the angle the player has cranked it to.
record HandCrankRenderer(KineticPartRenderer crank) implements BlockEntityRenderer<HandCrankBlockEntity> {
    @Override
    public void render(HandCrankBlockEntity handCrank, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        crank.render(handCrank, partialTick, pose, buffers, light, overlay);
        if (handCrank.getLevel() == null) return;
        BlockState state = handCrank.getBlockState();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(KineticTransforms.axisRotation(facing.getAxis()).rotationDegrees(handCrank.getIndependentAngle(partialTick)));
        KineticTransforms.faceTowards(pose, facing.getOpposite());
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.HAND_CRANK_HANDLE), state, pose.last(), buffers, FaceShading.of(handCrank.getLevel()), light);
        pose.popPose();
    }
}
