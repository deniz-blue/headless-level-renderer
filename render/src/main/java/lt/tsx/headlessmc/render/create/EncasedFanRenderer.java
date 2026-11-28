package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's EncasedFanRenderer: the shaft out of the back, and the propeller at five times the shaft's speed, never slower than 80 or faster than 1280.
record EncasedFanRenderer() implements BlockEntityRenderer<KineticBlockEntity> {
    @Override
    public void render(KineticBlockEntity fan, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (fan.getLevel() == null) return;
        BlockState state = fan.getBlockState();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        Direction.Axis axis = facing.getAxis();
        FaceShading shading = FaceShading.of(fan.getLevel());
        float startingAngle = KineticTransforms.startingAngle(state, axis, fan.getBlockPos());
        float speed = fan.getSpeed();
        float propellerSpeedFactor = speed == 0.0F ? 0.0F : Mth.clamp(Math.abs(speed) * 5.0F, 80.0F, 1280.0F) / Math.abs(speed);
        draw(PartialModels.SHAFT_HALF, fan, facing.getOpposite(), KineticTransforms.degrees(fan, axis, partialTick, 1.0F, startingAngle),
            LevelRenderer.getLightColor(fan.getLevel(), fan.getBlockPos().relative(facing.getOpposite())), pose, buffers, shading);
        draw(PartialModels.FAN_PROPELLER, fan, facing.getOpposite(), KineticTransforms.degrees(fan, axis, partialTick, propellerSpeedFactor, 0.0F),
            LevelRenderer.getLightColor(fan.getLevel(), fan.getBlockPos().relative(facing)), pose, buffers, shading);
    }

    private static void draw(
        ModelResourceLocation partial, KineticBlockEntity fan, Direction towards, float degrees, int light,
        PoseStack pose, MultiBufferSource buffers, FaceShading shading
    ) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(KineticTransforms.axisRotation(towards.getAxis()).rotationDegrees(degrees));
        KineticTransforms.faceTowards(pose, towards);
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(partial), fan.getBlockState(), pose.last(), buffers, shading, light);
        pose.popPose();
    }
}
