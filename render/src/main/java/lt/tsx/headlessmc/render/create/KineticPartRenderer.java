package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import java.util.Map;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

record KineticPartRenderer(Map<Block, Part> parts, Block shaft, Block largeCogwheel) implements BlockEntityRenderer<KineticBlockEntity> {
    enum Part { WHOLE_MODEL, SHAFT, SHAFT_HALF_FACING, SHAFT_HALF_FACING_AWAY }

    @Override
    public void render(KineticBlockEntity blockEntity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = blockEntity.getBlockState();
        Part part = parts.get(state.getBlock());
        if (part == null || blockEntity.getLevel() == null) return;
        Direction.Axis axis = KineticTransforms.rotationAxis(state);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, blockEntity, axis, partialTick, startingAngle(state, axis, blockEntity));
        BlockState modelState = state;
        BakedModel model = switch (part) {
            case WHOLE_MODEL -> Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            case SHAFT -> {
                modelState = shaft.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
                yield Minecraft.getInstance().getBlockRenderer().getBlockModel(modelState);
            }
            case SHAFT_HALF_FACING, SHAFT_HALF_FACING_AWAY -> {
                Direction facing = state.getValue(BlockStateProperties.FACING);
                KineticTransforms.faceTowards(pose, part == Part.SHAFT_HALF_FACING ? facing : facing.getOpposite());
                yield PartialModels.get(PartialModels.SHAFT_HALF);
            }
        };
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(model, modelState, pose.last(), buffers, FaceShading.of(blockEntity.getLevel()), light);
        pose.popPose();
    }

    // Create's KineticBlockEntityVisual.rotationOffset, which also turns large cogs a quarter tooth so they mesh with small ones.
    private float startingAngle(BlockState state, Direction.Axis axis, KineticBlockEntity blockEntity) {
        if (KineticTransforms.startsHalfToothOn(axis, blockEntity.getBlockPos())) return 22.5F;
        return state.getBlock() == largeCogwheel ? 11.25F : 0.0F;
    }
}
