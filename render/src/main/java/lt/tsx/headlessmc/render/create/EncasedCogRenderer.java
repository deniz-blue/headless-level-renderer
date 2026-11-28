package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Create's EncasedCogRenderer: the cog without its shaft, and a half shaft out of each end that has one.
record EncasedCogRenderer() implements BlockEntityRenderer<KineticBlockEntity> {
    @Override
    public void render(KineticBlockEntity blockEntity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (blockEntity.getLevel() == null) return;
        BlockState state = blockEntity.getBlockState();
        Direction.Axis axis = KineticTransforms.rotationAxis(state);
        FaceShading shading = FaceShading.of(blockEntity.getLevel());
        float shaftAngle = KineticTransforms.startsHalfToothOn(axis, blockEntity.getBlockPos()) ? 22.5F : 0.0F;
        ModelResourceLocation cog = ICogWheel.isLargeCog(state) ? PartialModels.SHAFTLESS_LARGE_COGWHEEL : PartialModels.SHAFTLESS_COGWHEEL;
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, blockEntity, axis, partialTick, KineticTransforms.startingAngle(state, axis, blockEntity.getBlockPos()));
        KineticTransforms.turnUpTowards(pose, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(cog), state, pose.last(), buffers, shading, light);
        pose.popPose();
        for (Direction end : new Direction[] {Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE)}) {
            if (!((IRotate) state.getBlock()).hasShaftTowards(blockEntity.getLevel(), blockEntity.getBlockPos(), state, end)) continue;
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            KineticTransforms.rotateAboutCentre(pose, blockEntity, axis, partialTick, shaftAngle);
            KineticTransforms.faceTowards(pose, end);
            pose.translate(-0.5F, -0.5F, -0.5F);
            ShadedModels.draw(PartialModels.get(PartialModels.SHAFT_HALF), state, pose.last(), buffers, shading, light);
            pose.popPose();
        }
    }
}
