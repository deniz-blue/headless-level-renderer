package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.transport.BeltInventory;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import java.util.Random;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class BeltRenderer implements BlockEntityRenderer<BeltBlockEntity> {
    @Override
    public boolean shouldRenderOffScreen(BeltBlockEntity belt) {
        return belt.isController();
    }

    @Override
    public void render(BeltBlockEntity belt, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = belt.getLevel();
        BlockState state = belt.getBlockState();
        if (level == null || !(state.getBlock() instanceof BeltBlock)) return;
        FaceShading shading = FaceShading.of(level);
        drawBelt(belt, state, level.getGameTime() + partialTick, pose, buffers, shading, light);
        if (belt.hasPulley()) drawPulley(belt, state, partialTick, pose, buffers, shading, light);
        if (belt.isController() && belt.beltLength > 0) drawItems(belt, state, partialTick, pose, buffers, overlay);
    }

    // Create's BeltRenderer.renderSafe: the belt's partial models turned to its slope, their texture scrolled by speed.
    private static void drawBelt(BeltBlockEntity belt, BlockState state, float time, PoseStack pose, MultiBufferSource buffers, FaceShading shading, int light) {
        BeltSlope slope = state.getValue(BeltBlock.SLOPE);
        BeltPart part = state.getValue(BeltBlock.PART);
        Direction facing = state.getValue(BeltBlock.HORIZONTAL_FACING);
        Direction.AxisDirection axisDirection = facing.getAxisDirection();
        boolean downward = slope == BeltSlope.DOWNWARD;
        boolean upward = slope == BeltSlope.UPWARD;
        boolean diagonal = downward || upward;
        boolean sideways = slope == BeltSlope.SIDEWAYS;
        boolean alongX = facing.getAxis() == Direction.Axis.X;
        boolean start = part == BeltPart.START;
        boolean end = part == BeltPart.END;
        if (downward || slope == BeltSlope.VERTICAL && axisDirection == Direction.AxisDirection.POSITIVE) {
            boolean swapped = start;
            start = end;
            end = swapped;
        }
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(KineticTransforms.horizontalAngle(facing) + (upward ? 180 : 0) + (sideways ? 270 : 0)));
        pose.mulPose(Axis.ZP.rotationDegrees(sideways ? 90 : 0));
        pose.mulPose(Axis.XP.rotationDegrees(!diagonal && slope != BeltSlope.HORIZONTAL ? 90 : 0));
        pose.translate(-0.5F, -0.5F, -0.5F);
        DyeColor color = belt.color.orElse(null);
        for (boolean bottom : new boolean[] {true, false}) {
            float speed = belt.getSpeed();
            ShadedModels.TextureScroll scroll = null;
            if (speed != 0 || color != null) {
                if (diagonal && (downward ^ alongX) || !sideways && !diagonal && alongX || sideways && axisDirection == Direction.AxisDirection.NEGATIVE) {
                    speed = -speed;
                }
                scroll = beltScroll(color, diagonal, bottom, speed * time * axisDirection.getStep());
            }
            BakedModel model = PartialModels.get(beltPartial(diagonal, start, end, bottom));
            ShadedModels.draw(model, state, RenderType.solid(), pose.last(), buffers.getBuffer(RenderType.solid()), shading, light, scroll, side -> true);
            if (diagonal) break;
        }
        pose.popPose();
    }

    private static ModelResourceLocation beltPartial(boolean diagonal, boolean start, boolean end, boolean bottom) {
        if (diagonal) return start ? PartialModels.BELT_DIAGONAL_START : end ? PartialModels.BELT_DIAGONAL_END : PartialModels.BELT_DIAGONAL_MIDDLE;
        if (bottom) return start ? PartialModels.BELT_START_BOTTOM : end ? PartialModels.BELT_END_BOTTOM : PartialModels.BELT_MIDDLE_BOTTOM;
        return start ? PartialModels.BELT_START : end ? PartialModels.BELT_END : PartialModels.BELT_MIDDLE;
    }

    // Create's AllSpriteShifts belt entries: each belt texture slides over a taller scrolling copy of itself.
    private static ShadedModels.TextureScroll beltScroll(@Nullable DyeColor color, boolean diagonal, boolean bottom, float distance) {
        String original = diagonal ? "block/belt_diagonal" : bottom ? "block/belt_offset" : "block/belt";
        String target;
        if (color == null) target = diagonal ? "block/belt_diagonal_scroll" : "block/belt_scroll";
        else target = "block/belt/" + color.getSerializedName() + (diagonal ? "_diagonal_scroll" : "_scroll");
        TextureAtlasSprite targetSprite = blockSprite(target);
        double scroll = distance / 504.0 + (bottom ? 0.5 : 0.0);
        scroll -= Math.floor(scroll);
        float v = (float) (scroll * (targetSprite.getV1() - targetSprite.getV0()) * (diagonal ? 0.375 : 0.5));
        return new ShadedModels.TextureScroll(blockSprite(original), targetSprite, 0.0F, v);
    }

    private static TextureAtlasSprite blockSprite(String path) {
        return Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS).getSprite(PartialModels.create(path));
    }

    private static void drawPulley(BeltBlockEntity belt, BlockState state, float partialTick, PoseStack pose, MultiBufferSource buffers, FaceShading shading, int light) {
        BeltSlope slope = state.getValue(BeltBlock.SLOPE);
        Direction pulleyAxis = slope == BeltSlope.SIDEWAYS ? Direction.UP : state.getValue(BeltBlock.HORIZONTAL_FACING).getClockWise();
        Direction.Axis axis = KineticTransforms.rotationAxis(state);
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        KineticTransforms.rotateAboutCentre(pose, belt, axis, partialTick, KineticTransforms.startsHalfToothOn(axis, belt.getBlockPos()) ? 22.5F : 0.0F);
        if (pulleyAxis.getAxis() == Direction.Axis.X) pose.mulPose(Axis.YP.rotationDegrees(90));
        if (pulleyAxis.getAxis() == Direction.Axis.Y) pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.translate(-0.5F, -0.5F, -0.5F);
        ShadedModels.draw(PartialModels.get(PartialModels.BELT_PULLEY), state, RenderType.solid(), pose.last(), buffers.getBuffer(RenderType.solid()), shading, light, null, side -> true);
        pose.popPose();
    }

    // Create's BeltRenderer.renderItem without the shadow under each item.
    private static void drawItems(BeltBlockEntity belt, BlockState state, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BeltInventory inventory = belt.getInventory();
        if (inventory == null) return;
        Direction facing = state.getValue(BeltBlock.HORIZONTAL_FACING);
        BeltSlope slope = state.getValue(BeltBlock.SLOPE);
        Vec3i step = facing.getNormal();
        int verticality = slope == BeltSlope.DOWNWARD ? -1 : slope == BeltSlope.UPWARD ? 1 : 0;
        boolean slopeAlongX = facing.getAxis() == Direction.Axis.X;
        boolean tiltForward = (slope == BeltSlope.DOWNWARD ^ facing.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (facing.getAxis() == Direction.Axis.Z);
        boolean sideAlongX = facing.getClockWise().getAxis() == Direction.Axis.X;
        Vec3 beltStart = Vec3.atLowerCornerOf(step).scale(-0.5).add(0.5, 0.9375, 0.5);
        ItemRenderer items = Minecraft.getInstance().getItemRenderer();
        pose.pushPose();
        pose.translate(beltStart.x, beltStart.y, beltStart.z);
        for (TransportedItemStack transported : inventory.getTransportedItems()) {
            boolean moving = belt.getSpeed() != 0;
            float offset = moving ? Mth.lerp(partialTick, transported.prevBeltPosition, transported.beltPosition) : transported.beltPosition;
            float sideOffset = moving ? Mth.lerp(partialTick, transported.prevSideOffset, transported.sideOffset) : transported.sideOffset;
            float rise = offset < 0.5F ? 0.0F : verticality * (Math.min(offset, belt.beltLength - 0.5F) - 0.5F);
            boolean onSlope = slope != BeltSlope.HORIZONTAL && Mth.clamp(offset, 0.5F, belt.beltLength - 0.5F) == offset;
            ItemStack stack = transported.stack;
            boolean upright = BeltHelper.isItemUpright(stack);
            BakedModel model = items.getModel(stack, belt.getLevel(), null, 0);
            boolean blockItem = model.isGui3d();
            boolean box = PackageItem.isPackage(stack);
            int segment = (int) Math.floor(offset);
            int itemLight = LevelRenderer.getLightColor(belt.getLevel(), belt.getBlockPos().offset(step.getX() * segment, verticality * segment, step.getZ() * segment));
            pose.pushPose();
            pose.translate(step.getX() * offset, step.getY() * offset + rise, step.getZ() * offset);
            float side = sideAlongX ? sideOffset : -sideOffset;
            pose.translate(sideAlongX ? side : 0.0F, 0.0F, sideAlongX ? 0.0F : side);
            if (!upright && onSlope) pose.mulPose((slopeAlongX ? Axis.ZP : Axis.XP).rotationDegrees(tiltForward ? -45.0F : 45.0F));
            if (onSlope) pose.translate(0.0F, 0.125F, 0.0F);
            if (upright) {
                Vec3 camera = Minecraft.getInstance().getBlockEntityRenderDispatcher().camera.getPosition();
                Vec3 towardsItem = BeltHelper.getVectorForOffset(belt, offset).subtract(camera);
                pose.mulPose(Axis.YP.rotation((float) (Mth.atan2(towardsItem.x, towardsItem.z) + Math.PI)));
                pose.translate(0.0, 0.09375, 0.0625);
            }
            Random random = new Random(transported.angle);
            int copies = Mth.log2(stack.getCount()) / 2;
            for (int copy = 0; copy <= copies; copy++) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(transported.angle));
                if (!blockItem && !upright) {
                    pose.translate(0.0, -0.09375, 0.0);
                    pose.mulPose(Axis.XP.rotationDegrees(90.0F));
                }
                if (blockItem && !box) pose.translate(random.nextFloat() * 0.0625F * copy, 0.0F, random.nextFloat() * 0.0625F * copy);
                if (box) {
                    pose.translate(0.0F, 0.25F, 0.0F);
                    pose.scale(1.5F, 1.5F, 1.5F);
                } else {
                    pose.scale(0.5F, 0.5F, 0.5F);
                }
                items.render(stack, ItemDisplayContext.FIXED, false, pose, buffers, itemLight, overlay, model);
                pose.popPose();
                if (upright) {
                    pose.translate(0.0F, 0.0F, -0.0625F);
                } else {
                    if (!blockItem) pose.mulPose(Axis.YP.rotationDegrees(10.0F));
                    pose.translate(0.0, blockItem ? 0.015625 : 0.0625, 0.0);
                }
            }
            pose.popPose();
        }
        pose.popPose();
    }
}
