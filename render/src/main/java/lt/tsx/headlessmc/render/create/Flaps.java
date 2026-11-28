package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.logistics.FlapStuffs;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Create's FlapStuffs.renderFlaps: four flaps side by side across an opening, each swung about its pivot by how far items last pushed it.
final class Flaps {
    private Flaps() {
    }

    static void draw(
        BakedModel flap, BlockState state, Direction side, Vec3 pivot, float swing, float depth, PoseStack pose, MultiBufferSource buffers, FaceShading shading, int light
    ) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(KineticTransforms.horizontalAngle(side.getOpposite())));
        pose.translate(-0.5F, -0.5F, -0.5F);
        pose.translate(FlapStuffs.X_OFFSET, 0.0F, depth);
        for (int segment = 0; segment < FlapStuffs.FLAP_COUNT; segment++) {
            pose.pushPose();
            pose.translate(pivot.x, pivot.y, pivot.z);
            pose.mulPose(Axis.XP.rotationDegrees(FlapStuffs.flapAngle(swing, segment)));
            pose.translate(-pivot.x, -pivot.y, -pivot.z);
            ShadedModels.draw(flap, state, pose.last(), buffers, shading, light);
            pose.popPose();
            pose.translate(FlapStuffs.SEGMENT_STEP, 0.0F, 0.0F);
        }
        pose.popPose();
    }
}
