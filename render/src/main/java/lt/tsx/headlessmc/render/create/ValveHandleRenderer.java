package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.crank.ValveHandleBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

// Create's ValveHandleBlockEntity.getIndependentAngle reads the client-only KineticBlockEntityRenderer while the network turns the valve, so that case turns as any whole kinetic model does.
record ValveHandleRenderer(KineticPartRenderer turning) implements BlockEntityRenderer<ValveHandleBlockEntity> {
    @Override
    public void render(ValveHandleBlockEntity valve, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (valve.getLevel() == null) return;
        if (valve.inUse == 0 && valve.hasSource() && valve.getSpeed() != 0.0F) {
            turning.render(valve, partialTick, pose, buffers, light, overlay);
            return;
        }
        BlockState state = valve.getBlockState();
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(KineticTransforms.axisRotation(state.getValue(BlockStateProperties.FACING).getAxis()).rotationDegrees(valve.getIndependentAngle(partialTick)));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(
            Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose.last(), buffers, FaceShading.of(valve.getLevel()), light
        );
        pose.popPose();
    }
}
