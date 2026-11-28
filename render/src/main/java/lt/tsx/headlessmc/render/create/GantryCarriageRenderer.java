package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.contraptions.gantry.GantryCarriageBlock;
import com.simibubi.create.content.contraptions.gantry.GantryCarriageBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Create's GantryCarriageRenderer: the shaft through the middle, and the cogs turning against the gantry shaft at half the shaft's angle.
record GantryCarriageRenderer(KineticPartRenderer shaft) implements BlockEntityRenderer<GantryCarriageBlockEntity> {
    @Override
    public void render(GantryCarriageBlockEntity carriage, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        shaft.render(carriage, partialTick, pose, buffers, light, overlay);
        if (carriage.getLevel() == null) return;
        BlockState state = carriage.getBlockState();
        Direction facing = state.getValue(GantryCarriageBlock.FACING);
        boolean alongFirst = state.getValue(GantryCarriageBlock.AXIS_ALONG_FIRST_COORDINATE);
        Direction.Axis rotationAxis = KineticTransforms.rotationAxis(state);
        BlockPos cogsPos = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? carriage.getBlockPos() : carriage.getBlockPos().relative(facing.getOpposite());
        float time = carriage.getLevel().getGameTime() + partialTick;
        float startingAngle = (KineticTransforms.startsHalfToothOn(rotationAxis, cogsPos) ? 22.5F : 0.0F) + carriage.getRotationAngleOffset(rotationAxis);
        float degrees = (time * carriage.getSpeed() * 0.15F + startingAngle) % 360.0F;
        Direction.Axis gantryAxis = Direction.Axis.X;
        for (Direction.Axis axis : Direction.Axis.values()) {
            if (axis != rotationAxis && axis != facing.getAxis()) gantryAxis = axis;
        }
        if (gantryAxis == Direction.Axis.X && facing == Direction.UP) degrees = -degrees;
        if (gantryAxis == Direction.Axis.Y && (facing == Direction.NORTH || facing == Direction.EAST)) degrees = -degrees;

        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(KineticTransforms.horizontalAngle(facing)));
        pose.mulPose(Axis.XP.rotationDegrees(facing == Direction.UP ? 0.0F : facing == Direction.DOWN ? 180.0F : 90.0F));
        pose.mulPose(Axis.YP.rotationDegrees(alongFirst ^ facing.getAxis() == Direction.Axis.X ? 0.0F : 90.0F));
        pose.translate(0.0F, -0.5625F, 0.0F);
        pose.mulPose(Axis.XP.rotationDegrees(-degrees));
        pose.translate(0.0F, 0.5625F, 0.0F);
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.GANTRY_COGS), state, pose.last(), buffers, FaceShading.of(carriage.getLevel()), light);
        pose.popPose();
    }
}
