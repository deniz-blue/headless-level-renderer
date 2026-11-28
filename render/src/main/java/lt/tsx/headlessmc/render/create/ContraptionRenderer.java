package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import java.util.Map;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

// Create's ContraptionEntityRenderer draws a contraption's blocks after AbstractContraptionEntity.applyLocalTransforms, which is @OnlyIn(CLIENT) and so stripped from a dedicated server; its subclasses' transforms are redone here from their public getters.
final class ContraptionRenderer extends EntityRenderer<AbstractContraptionEntity> {
    ContraptionRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(AbstractContraptionEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public boolean shouldRender(AbstractContraptionEntity entity, Frustum frustum, double cameraX, double cameraY, double cameraZ) {
        return entity.getContraption() != null && super.shouldRender(entity, frustum, cameraX, cameraY, cameraZ);
    }

    @Override
    public void render(AbstractContraptionEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Contraption contraption = entity.getContraption();
        if (contraption == null) return;
        FaceShading shading = FaceShading.of(entity.level());
        Map<BlockPos, StructureBlockInfo> blocks = contraption.getBlocks();
        pose.pushPose();
        applyLocalTransforms(entity, pose, partialTick);
        for (StructureBlockInfo block : blocks.values()) {
            BlockState state = block.state();
            if (state.getRenderShape() != RenderShape.MODEL || CreateOnServerViews.leftOutOfSections(state)) continue;
            BlockPos local = block.pos();
            pose.pushPose();
            pose.translate(local.getX(), local.getY(), local.getZ());
            ShadedModels.draw(
                Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose.last(), buffers, shading,
                lightAt(entity, local, partialTick), side -> !hiddenBy(blocks.get(local.relative(side)), state, side)
            );
            pose.popPose();
        }
        drawBlockEntities(entity, partialTick, pose, buffers);
        pose.popPose();
    }

    // Create's BlockEntityRenderHelper skips a block entity whose renderer throws.
    private static void drawBlockEntities(AbstractContraptionEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        for (BlockEntity blockEntity : entity.getContraption().getOrCreateClientContraptionLazy().renderedBlockEntityView) {
            BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(blockEntity);
            if (renderer == null) continue;
            BlockPos local = blockEntity.getBlockPos();
            pose.pushPose();
            pose.translate(local.getX(), local.getY(), local.getZ());
            try {
                renderer.render(blockEntity, partialTick, pose, buffers, lightAt(entity, local, partialTick), OverlayTexture.NO_OVERLAY);
            } catch (RuntimeException ignored) {
            }
            pose.popPose();
        }
    }

    private static int lightAt(AbstractContraptionEntity entity, BlockPos local, float partialTick) {
        return LevelRenderer.getLightColor(entity.level(), BlockPos.containing(entity.toGlobalVector(Vec3.atCenterOf(local), partialTick)));
    }

    private static boolean hiddenBy(StructureBlockInfo neighbour, BlockState state, Direction side) {
        if (neighbour == null) return false;
        return neighbour.state().isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || state.skipRendering(neighbour.state(), side);
    }

    private static void applyLocalTransforms(AbstractContraptionEntity entity, PoseStack pose, float partialTick) {
        if (entity instanceof ControlledContraptionEntity controlled) {
            Direction.Axis axis = controlled.getRotationAxis();
            if (axis == null) return;
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.mulPose(KineticTransforms.axisRotation(axis).rotationDegrees(controlled.getAngle(partialTick)));
            pose.translate(-0.5F, -0.5F, -0.5F);
        } else if (entity instanceof OrientedContraptionEntity oriented) {
            pose.translate(-0.5F, 0.0F, -0.5F);
            Vec3 offset = offsetOnVehicle(oriented, partialTick);
            pose.translate(offset.x, offset.y, offset.z);
            pose.translate(0.5F, 0.5F, 0.5F);
            pose.mulPose(Axis.YP.rotationDegrees(oriented.getViewYRot(partialTick)));
            pose.mulPose(Axis.ZP.rotationDegrees(oriented.getViewXRot(partialTick)));
            pose.mulPose(Axis.YP.rotationDegrees(oriented.getInitialYaw()));
            pose.translate(-0.5F, -0.5F, -0.5F);
        }
    }

    // Create's OrientedContraptionEntity.repositionOnCart and repositionOnContraption.
    private static Vec3 offsetOnVehicle(OrientedContraptionEntity entity, float partialTick) {
        Entity vehicle = entity.getVehicle();
        if (vehicle instanceof AbstractContraptionEntity parent && parent.getVehicle() instanceof AbstractMinecart cart) return offsetOnCart(cart, partialTick);
        if (vehicle instanceof AbstractMinecart cart) return offsetOnCart(cart, partialTick);
        if (!(vehicle instanceof AbstractContraptionEntity parent)) return Vec3.ZERO;
        Vec3 seat = parent.getPassengerPosition(entity, partialTick);
        if (seat == null) return Vec3.ZERO;
        return seat.subtract(Mth.lerp(partialTick, entity.xOld, entity.getX()), Mth.lerp(partialTick, entity.yOld, entity.getY()), Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    private static Vec3 offsetOnCart(AbstractMinecart cart, float partialTick) {
        double x = Mth.lerp(partialTick, cart.xOld, cart.getX());
        double y = Mth.lerp(partialTick, cart.yOld, cart.getY());
        double z = Mth.lerp(partialTick, cart.zOld, cart.getZ());
        Vec3 onRail = cart.getPos(x, y, z);
        if (onRail == null) return Vec3.ZERO;
        Vec3 front = cart.getPosOffs(x, y, z, 0.3);
        Vec3 back = cart.getPosOffs(x, y, z, -0.3);
        if (front == null) front = onRail;
        if (back == null) back = onRail;
        return new Vec3(onRail.x - x, (front.y + back.y) / 2.0 - y, onRail.z - z);
    }
}
