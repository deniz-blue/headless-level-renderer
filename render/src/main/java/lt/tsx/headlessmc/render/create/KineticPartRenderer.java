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

record KineticPartRenderer(Map<Block, Part> parts, Block shaft) implements BlockEntityRenderer<KineticBlockEntity> {
    enum Part {
        WHOLE_MODEL(true), LARGE_COGWHEEL(true), SHAFT(false), SHAFT_HALF_FACING(false), SHAFT_HALF_FACING_AWAY(false),
        MILLSTONE_COG(false), PUMP_COG(false), DRILL_HEAD(false);

        final boolean replacesBlockModel;

        Part(boolean replacesBlockModel) {
            this.replacesBlockModel = replacesBlockModel;
        }
    }

    @Override
    public void render(KineticBlockEntity blockEntity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = blockEntity.getBlockState();
        Part part = parts.get(state.getBlock());
        if (part == null || blockEntity.getLevel() == null) return;
        Direction.Axis axis = KineticTransforms.rotationAxis(state);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, blockEntity, axis, partialTick, KineticTransforms.startingAngle(state, axis, blockEntity.getBlockPos()));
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
            case LARGE_COGWHEEL -> {
                KineticTransforms.turnUpTowards(pose, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
                yield PartialModels.get(PartialModels.SHAFTLESS_LARGE_COGWHEEL);
            }
            case MILLSTONE_COG -> PartialModels.get(PartialModels.MILLSTONE_COG);
            case PUMP_COG, DRILL_HEAD -> {
                KineticTransforms.faceTowards(pose, state.getValue(BlockStateProperties.FACING));
                yield PartialModels.get(part == Part.PUMP_COG ? PartialModels.PUMP_COG : PartialModels.DRILL_HEAD);
            }
        };
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(model, modelState, pose.last(), buffers, FaceShading.of(blockEntity.getLevel()), light);
        pose.popPose();
        if (part == Part.LARGE_COGWHEEL) drawLargeCogwheelShaft(blockEntity, axis, partialTick, pose, buffers, light);
    }

    // Create's BracketedKineticBlockEntityRenderer turns a large cogwheel's shaft without the cog's quarter tooth, so it lines up with the shafts it meets.
    private static void drawLargeCogwheelShaft(KineticBlockEntity cogwheel, Direction.Axis axis, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, cogwheel, axis, partialTick, KineticTransforms.startsHalfToothOn(axis, cogwheel.getBlockPos()) ? 22.5F : 0.0F);
        KineticTransforms.turnUpTowards(pose, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.COGWHEEL_SHAFT), cogwheel.getBlockState(), pose.last(), buffers, FaceShading.of(cogwheel.getLevel()), light);
        pose.popPose();
    }
}
