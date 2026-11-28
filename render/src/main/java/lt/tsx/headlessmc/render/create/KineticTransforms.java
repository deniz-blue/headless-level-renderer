package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

final class KineticTransforms {
    private KineticTransforms() {
    }

    static Direction.Axis rotationAxis(BlockState state) {
        return ((IRotate) state.getBlock()).getRotationAxis(state);
    }

    static void rotateAboutCentre(PoseStack pose, KineticBlockEntity blockEntity, Direction.Axis axis, float partialTick, float startingAngle) {
        float time = blockEntity.getLevel().getGameTime() + partialTick;
        float degrees = (time * blockEntity.getSpeed() * 0.3F + startingAngle + blockEntity.getRotationAngleOffset(axis)) % 360.0F;
        pose.mulPose(axisRotation(axis).rotationDegrees(degrees));
    }

    // Create's KineticBlockEntityVisual.shouldOffset: every other block along a line of cogs starts half a tooth further round, so their teeth mesh.
    static boolean startsHalfToothOn(Direction.Axis axis, BlockPos pos) {
        int x = axis == Direction.Axis.X ? 0 : pos.getX();
        int y = axis == Direction.Axis.Y ? 0 : pos.getY();
        int z = axis == Direction.Axis.Z ? 0 : pos.getZ();
        return (x + y + z) % 2 == 0;
    }

    // Create's AngleHelper.horizontalAngle, which its partial models are turned by.
    static float horizontalAngle(Direction facing) {
        if (facing.getAxis().isVertical()) return 0.0F;
        return facing.getAxis() == Direction.Axis.X ? -facing.toYRot() : facing.toYRot();
    }

    // Create's CachedBuffers.rotateToFace, which turns its partial models from north to the given side.
    static void faceTowards(PoseStack pose, Direction facing) {
        float pitch = facing == Direction.UP ? -90.0F : facing == Direction.DOWN ? 90.0F : 0.0F;
        pose.mulPose(Axis.YP.rotationDegrees(horizontalAngle(facing)));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
    }

    static Axis axisRotation(Direction.Axis axis) {
        return switch (axis) {
            case X -> Axis.XP;
            case Y -> Axis.YP;
            case Z -> Axis.ZP;
        };
    }
}
