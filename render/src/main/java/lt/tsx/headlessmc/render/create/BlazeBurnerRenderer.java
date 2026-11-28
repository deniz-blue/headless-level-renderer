package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.fluids.tank.FluidTankBlock;
import com.simibubi.create.content.processing.basin.BasinBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Create's BlazeBurnerRenderer.renderShared, with the head's rise and turn taken from the state the client animates towards.
final class BlazeBurnerRenderer implements BlockEntityRenderer<BlazeBurnerBlockEntity> {
    @Override
    public void render(BlazeBurnerBlockEntity burner, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = burner.getLevel();
        BlazeBurnerBlock.HeatLevel heat = burner.getHeatLevelFromBlock();
        if (level == null || heat == BlazeBurnerBlock.HeatLevel.NONE) return;
        BlockState state = burner.getBlockState();
        FaceShading shading = FaceShading.of(level);
        boolean working = heat.isAtLeast(BlazeBurnerBlock.HeatLevel.FADING) && heatsBlockAbove(level, burner.getBlockPos());
        float rise = working ? 0.175F : 0.0F;
        float headDegrees = working ? headFacingDegrees(state) : headTowardsCameraDegrees(burner.getBlockPos());
        float time = level.getGameTime() + partialTick;
        float bobTime = time + burner.getBlockPos().hashCode() % 13 * 16.0F;
        float bobScale = heat.isAtLeast(BlazeBurnerBlock.HeatLevel.FADING) ? 64.0F : 16.0F;
        float headBob = Mth.sin((float) (bobTime / 16.0F % (Math.PI * 2))) / bobScale;
        float smallRodsBob = Mth.sin((float) ((bobTime / 16.0F + Math.PI) % (Math.PI * 2))) / bobScale;
        float largeRodsBob = Mth.sin((float) ((bobTime / 16.0F + Math.PI / 2) % (Math.PI * 2))) / bobScale;
        float headY = headBob - rise * 0.75F;

        ModelResourceLocation head = headModel(heat, working);
        drawPart(head, state, pose, buffers, shading, RenderType.solid(), headY, headDegrees, null);
        if (burner.goggles) {
            drawPart(head == PartialModels.BLAZE_INERT ? PartialModels.BLAZE_GOGGLES_SMALL : PartialModels.BLAZE_GOGGLES, state, pose, buffers, shading, RenderType.solid(), headY + 0.5F, headDegrees, null);
        }
        ModelResourceLocation hat = burner.hat ? PartialModels.TRAIN_HAT : burner.stockKeeper ? PartialModels.LOGISTICS_HAT : null;
        if (hat != null) drawHat(hat, head == PartialModels.BLAZE_INERT, state, pose, buffers, shading, headY, headDegrees);
        if (heat.isAtLeast(BlazeBurnerBlock.HeatLevel.FADING)) {
            boolean seething = heat == BlazeBurnerBlock.HeatLevel.SEETHING;
            drawPart(seething ? PartialModels.BLAZE_SUPER_RODS : PartialModels.BLAZE_RODS, state, pose, buffers, shading, RenderType.solid(), smallRodsBob + rise + 0.125F, 0.0F, null);
            drawPart(seething ? PartialModels.BLAZE_SUPER_RODS_2 : PartialModels.BLAZE_RODS_2, state, pose, buffers, shading, RenderType.solid(), largeRodsBob + rise - 0.1875F, 0.0F, null);
        }
        if (working) {
            drawPart(PartialModels.BLAZE_FLAME, state, pose, buffers, shading, RenderType.cutoutMipped(), 0.0F, headDegrees, flameScroll(heat, time));
        }
    }

    // Create's BlazeBurnerBlockEntity.isValidBlockAbove looks for the basin's block entity, which Level.getBlockEntity hides from every thread but the server's.
    private static boolean heatsBlockAbove(Level level, BlockPos pos) {
        Block above = level.getBlockState(pos.above()).getBlock();
        return above instanceof BasinBlock || above instanceof FluidTankBlock;
    }

    private static ModelResourceLocation headModel(BlazeBurnerBlock.HeatLevel heat, boolean working) {
        if (heat.isAtLeast(BlazeBurnerBlock.HeatLevel.SEETHING)) return working ? PartialModels.BLAZE_SUPER_ACTIVE : PartialModels.BLAZE_SUPER;
        if (!heat.isAtLeast(BlazeBurnerBlock.HeatLevel.FADING)) return PartialModels.BLAZE_INERT;
        return working && heat.isAtLeast(BlazeBurnerBlock.HeatLevel.KINDLED) ? PartialModels.BLAZE_ACTIVE : PartialModels.BLAZE_IDLE;
    }

    private static float headFacingDegrees(BlockState state) {
        Direction facing = state.getOptionalValue(BlazeBurnerBlock.FACING).orElse(Direction.SOUTH);
        return (KineticTransforms.horizontalAngle(facing) + 180.0F) % 360.0F;
    }

    private static float headTowardsCameraDegrees(BlockPos pos) {
        Vec3 camera = Minecraft.getInstance().getBlockEntityRenderDispatcher().camera.getPosition();
        return (float) Math.toDegrees(-Mth.atan2(camera.z - (pos.getZ() + 0.5), camera.x - (pos.getX() + 0.5))) - 90.0F;
    }

    private static ShadedModels.TextureScroll flameScroll(BlazeBurnerBlock.HeatLevel heat, float time) {
        TextureAtlas blocks = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite original = blocks.getSprite(PartialModels.create("block/blaze_burner_flame"));
        TextureAtlasSprite target = blocks.getSprite(PartialModels.create(
            heat == BlazeBurnerBlock.HeatLevel.SEETHING ? "block/blaze_burner_flame_superheated_scroll" : "block/blaze_burner_flame_scroll"
        ));
        float speed = 0.03125F + 0.015625F * heat.ordinal();
        double v = speed * time;
        double u = speed * time / 2.0F;
        v = (v - Math.floor(v)) * (target.getV1() - target.getV0()) / 2.0;
        u = (u - Math.floor(u)) * (target.getU1() - target.getU0()) / 2.0;
        return new ShadedModels.TextureScroll(original, target, (float) u, (float) v);
    }

    private static void drawPart(
        ModelResourceLocation part, BlockState state, PoseStack pose, MultiBufferSource buffers, FaceShading shading, RenderType renderType,
        float y, float degrees, @Nullable ShadedModels.TextureScroll scroll
    ) {
        pose.pushPose();
        pose.translate(0.5F, y, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
        pose.translate(-0.5F, 0.0F, -0.5F);
        ShadedModels.draw(PartialModels.get(part), state, renderType, pose.last(), buffers.getBuffer(renderType), shading, ShadedModels.FULL_BRIGHT, scroll, side -> true);
        pose.popPose();
    }

    private static void drawHat(ModelResourceLocation hat, boolean onSmallHead, BlockState state, PoseStack pose, MultiBufferSource buffers, FaceShading shading, float headY, float headDegrees) {
        pose.pushPose();
        pose.translate(0.0F, headY, 0.0F);
        if (onSmallHead) {
            pose.translate(0.0F, 0.5F, 0.0F);
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.scale(0.75F, 0.75F, 0.75F);
            pose.translate(-0.5F, -0.5F, -0.5F);
        } else {
            pose.translate(0.0F, 0.75F, 0.0F);
        }
        pose.translate(0.5F, 0.0F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(headDegrees + 180.0F));
        ShadedModels.draw(PartialModels.get(hat), state, RenderType.cutoutMipped(), pose.last(), buffers.getBuffer(RenderType.cutoutMipped()), shading, ShadedModels.FULL_BRIGHT, null, side -> true);
        pose.popPose();
    }
}
