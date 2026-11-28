package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Create's GearboxRenderer and SplitShaftRenderer: a gearbox turns a half shaft on each of its four open sides, a clutch or gearshift one on each end at that end's speed.
record ShaftHalvesRenderer() implements BlockEntityRenderer<KineticBlockEntity> {
    @Override
    public void render(KineticBlockEntity blockEntity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (blockEntity.getLevel() == null) return;
        BlockState state = blockEntity.getBlockState();
        Direction.Axis blockAxis = KineticTransforms.rotationAxis(state);
        FaceShading shading = FaceShading.of(blockEntity.getLevel());
        for (Direction side : Direction.values()) {
            boolean splitShaft = blockEntity instanceof SplitShaftBlockEntity;
            if ((side.getAxis() == blockAxis) != splitShaft) continue;
            float speedFactor = blockEntity instanceof SplitShaftBlockEntity split ? split.getRotationSpeedModifier(side) : gearboxTurn(blockEntity, side);
            float startingAngle = KineticTransforms.startsHalfToothOn(side.getAxis(), blockEntity.getBlockPos()) ? 22.5F : 0.0F;
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.mulPose(KineticTransforms.axisRotation(side.getAxis()).rotationDegrees(KineticTransforms.degrees(blockEntity, side.getAxis(), partialTick, speedFactor, startingAngle)));
            KineticTransforms.faceTowards(pose, side);
            pose.translate(-0.5F, -0.5F, -0.5F);
            ShadedModels.draw(PartialModels.get(PartialModels.SHAFT_HALF), state, pose.last(), buffers, shading, light);
            pose.popPose();
        }
    }

    private static float gearboxTurn(KineticBlockEntity gearbox, Direction side) {
        if (!gearbox.hasSource()) return 1.0F;
        BlockPos source = gearbox.source.subtract(gearbox.getBlockPos());
        Direction sourceSide = Direction.getNearest(source.getX(), source.getY(), source.getZ());
        if (sourceSide.getAxis() == side.getAxis()) return sourceSide == side ? 1.0F : -1.0F;
        return sourceSide.getAxisDirection() == side.getAxisDirection() ? -1.0F : 1.0F;
    }
}
