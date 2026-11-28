package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.function.Predicate;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

final class ShadedModels {
    static final int FULL_BRIGHT = 0xF000F0;
    private static final Direction[] QUAD_SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final int VERTEX_INTS = 8;
    private static final int U_INT = 4;

    record TextureScroll(TextureAtlasSprite original, TextureAtlasSprite target, float u, float v) {
        BakedQuad apply(BakedQuad quad) {
            if (quad.getSprite() != original) return quad;
            int[] vertices = quad.getVertices().clone();
            for (int vertex = 0; vertex < vertices.length / VERTEX_INTS; vertex++) {
                int at = vertex * VERTEX_INTS + U_INT;
                vertices[at] = Float.floatToRawIntBits(Float.intBitsToFloat(vertices[at]) - original.getU0() + target.getU0() + u);
                vertices[at + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(vertices[at + 1]) - original.getV0() + target.getV0() + v);
            }
            return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), target, quad.isShade(), quad.hasAmbientOcclusion());
        }
    }

    private ShadedModels() {
    }

    static void draw(BakedModel model, BlockState state, PoseStack.Pose pose, MultiBufferSource buffers, FaceShading shading, int light) {
        draw(model, state, pose, buffers, shading, light, side -> true);
    }

    static void draw(BakedModel model, BlockState state, PoseStack.Pose pose, MultiBufferSource buffers, FaceShading shading, int light, Predicate<Direction> drawsSide) {
        RandomSource random = RandomSource.create(42L);
        for (RenderType renderType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
            draw(model, state, renderType, pose, buffers.getBuffer(renderType), shading, light, null, drawsSide);
        }
    }

    static void draw(
        BakedModel model, BlockState state, RenderType renderType, PoseStack.Pose pose, VertexConsumer consumer, FaceShading shading, int light,
        @Nullable TextureScroll scroll, Predicate<Direction> drawsSide
    ) {
        RandomSource random = RandomSource.create(42L);
        int[] lights = {light, light, light, light};
        float[] shades = new float[4];
        Vector3f normal = new Vector3f();
        for (Direction side : QUAD_SIDES) {
            if (side != null && !drawsSide.test(side)) continue;
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(state, side, random, ModelData.EMPTY, renderType)) {
                pose.normal().transform(normal.set(quad.getDirection().step()));
                Arrays.fill(shades, shading.shade(normal.x(), normal.y(), normal.z(), quad.isShade()));
                BakedQuad drawn = scroll == null ? quad : scroll.apply(quad);
                consumer.putBulkData(pose, drawn, shades, 1.0F, 1.0F, 1.0F, 1.0F, lights, OverlayTexture.NO_OVERLAY, false);
            }
        }
    }
}
