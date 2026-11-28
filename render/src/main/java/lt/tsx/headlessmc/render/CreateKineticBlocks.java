package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

public final class CreateKineticBlocks {
    private static final ModelResourceLocation SHAFT_HALF = ModelResourceLocation.standalone(create("block/shaft_half"));
    private static volatile Map<Block, SpinningPart> spinningParts = Map.of();
    private static final Direction[] QUAD_SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private enum SpinningPart { WHOLE_MODEL, SHAFT, SHAFT_HALF_FACING, SHAFT_HALF_FACING_AWAY }

    private CreateKineticBlocks() {
    }

    public static void requestShaftHalfModel(ModelEvent.RegisterAdditional event) {
        event.register(SHAFT_HALF);
    }

    public static void registerSpinningRenderers() {
        Map<Block, SpinningPart> parts = Map.of(
            block("shaft"), SpinningPart.WHOLE_MODEL,
            block("cogwheel"), SpinningPart.WHOLE_MODEL,
            block("large_cogwheel"), SpinningPart.WHOLE_MODEL,
            block("andesite_encased_shaft"), SpinningPart.SHAFT,
            block("brass_encased_shaft"), SpinningPart.SHAFT,
            block("creative_motor"), SpinningPart.SHAFT_HALF_FACING,
            block("mechanical_bearing"), SpinningPart.SHAFT_HALF_FACING_AWAY
        );
        SpinningPartRenderer renderer = new SpinningPartRenderer(KineticBlockEntityMethods.find(), block("shaft"), block("large_cogwheel"));
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (parts.keySet().stream().anyMatch(block -> type.isValid(block.defaultBlockState()))) {
                BlockEntityRenderers.register(type, context -> renderer);
            }
        }
        spinningParts = parts;
    }

    public static boolean spinsWholeModel(BlockState state) {
        return spinningParts.get(state.getBlock()) == SpinningPart.WHOLE_MODEL;
    }

    private static ResourceLocation create(String path) {
        return ResourceLocation.fromNamespaceAndPath("create", path);
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(create(path));
    }

    private record KineticBlockEntityMethods(MethodHandle speed, MethodHandle angleOffset, MethodHandle rotationAxis) {
        static KineticBlockEntityMethods find() {
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> blockEntity = Class.forName("com.simibubi.create.content.kinetics.base.KineticBlockEntity");
                Class<?> rotatingBlock = Class.forName("com.simibubi.create.content.kinetics.base.IRotate");
                return new KineticBlockEntityMethods(
                    lookup.findVirtual(blockEntity, "getSpeed", MethodType.methodType(float.class)),
                    lookup.findVirtual(blockEntity, "getRotationAngleOffset", MethodType.methodType(int.class, Direction.Axis.class)),
                    lookup.findVirtual(rotatingBlock, "getRotationAxis", MethodType.methodType(Direction.Axis.class, BlockState.class))
                );
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Create's kinetic block entity no longer has the methods level views read", e);
            }
        }

        float speed(BlockEntity blockEntity) throws Throwable {
            return (float) speed.invoke(blockEntity);
        }

        int angleOffset(BlockEntity blockEntity, Direction.Axis axis) throws Throwable {
            return (int) angleOffset.invoke(blockEntity, axis);
        }

        Direction.Axis rotationAxis(BlockState state) throws Throwable {
            return (Direction.Axis) rotationAxis.invoke(state.getBlock(), state);
        }
    }

    private record SpinningPartRenderer(KineticBlockEntityMethods kinetic, Block shaft, Block largeCogwheel) implements BlockEntityRenderer<BlockEntity> {
        @Override
        public void render(BlockEntity blockEntity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            BlockState state = blockEntity.getBlockState();
            SpinningPart part = spinningParts.get(state.getBlock());
            Level level = blockEntity.getLevel();
            if (part == null || level == null) return;
            Direction.Axis axis;
            float degrees;
            try {
                axis = kinetic.rotationAxis(state);
                float time = level.getGameTime() + partialTick;
                degrees = (time * kinetic.speed(blockEntity) * 0.3F + startingAngle(state, axis, blockEntity) + kinetic.angleOffset(blockEntity, axis)) % 360.0F;
            } catch (Throwable e) {
                throw new IllegalStateException("could not read the rotation of " + blockEntity.getType(), e);
            }
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.mulPose(axisRotation(axis).rotationDegrees(degrees));
            BlockState modelState = state;
            BakedModel model = switch (part) {
                case WHOLE_MODEL -> Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
                case SHAFT -> {
                    modelState = shaft.defaultBlockState().setValue(BlockStateProperties.AXIS, axis);
                    yield Minecraft.getInstance().getBlockRenderer().getBlockModel(modelState);
                }
                case SHAFT_HALF_FACING, SHAFT_HALF_FACING_AWAY -> {
                    Direction facing = state.getValue(BlockStateProperties.FACING);
                    faceTowards(pose, part == SpinningPart.SHAFT_HALF_FACING ? facing : facing.getOpposite());
                    yield Minecraft.getInstance().getModelManager().getModel(SHAFT_HALF);
                }
            };
            pose.translate(-0.5F, -0.5F, -0.5F);
            drawShaded(model, modelState, FaceShading.of(level), pose.last(), buffers, light, overlay);
            pose.popPose();
        }

        // Create's KineticBlockEntityVisual.rotationOffset, which staggers neighbouring cogs so their teeth mesh.
        private float startingAngle(BlockState state, Direction.Axis axis, BlockEntity blockEntity) {
            int x = axis == Direction.Axis.X ? 0 : blockEntity.getBlockPos().getX();
            int y = axis == Direction.Axis.Y ? 0 : blockEntity.getBlockPos().getY();
            int z = axis == Direction.Axis.Z ? 0 : blockEntity.getBlockPos().getZ();
            if ((x + y + z) % 2 == 0) return 22.5F;
            return state.getBlock() == largeCogwheel ? 11.25F : 0.0F;
        }

        // Create's CachedBuffers.rotateToFace, which turns its partial models from north to the given side.
        private static void faceTowards(PoseStack pose, Direction facing) {
            float yaw = facing.getAxis().isVertical() ? 0.0F : facing.getAxis() == Direction.Axis.X ? -facing.toYRot() : facing.toYRot();
            float pitch = facing == Direction.UP ? -90.0F : facing == Direction.DOWN ? 90.0F : 0.0F;
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
        }

        private static Axis axisRotation(Direction.Axis axis) {
            return switch (axis) {
                case X -> Axis.XP;
                case Y -> Axis.YP;
                case Z -> Axis.ZP;
            };
        }

        private static void drawShaded(BakedModel model, BlockState state, FaceShading shading, PoseStack.Pose pose, MultiBufferSource buffers, int light, int overlay) {
            RandomSource random = RandomSource.create(42L);
            int[] lights = {light, light, light, light};
            Vector3f normal = new Vector3f();
            for (RenderType renderType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                VertexConsumer consumer = buffers.getBuffer(renderType);
                for (Direction side : QUAD_SIDES) {
                    random.setSeed(42L);
                    for (BakedQuad quad : model.getQuads(state, side, random, ModelData.EMPTY, renderType)) {
                        pose.normal().transform(normal.set(quad.getDirection().step()));
                        float shade = shading.shade(normal.x(), normal.y(), normal.z(), quad.isShade());
                        consumer.putBulkData(pose, quad, new float[] {shade, shade, shade, shade}, 1.0F, 1.0F, 1.0F, 1.0F, lights, overlay, false);
                    }
                }
            }
        }
    }
}
