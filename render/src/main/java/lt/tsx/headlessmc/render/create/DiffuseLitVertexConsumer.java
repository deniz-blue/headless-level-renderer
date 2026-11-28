package lt.tsx.headlessmc.render.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.ToIntFunction;
import lt.tsx.headlessmc.render.FaceShading;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Vector3f;
import org.joml.Vector3fc;

record DiffuseLitVertexConsumer(VertexConsumer target, FaceShading shading, ToIntFunction<Vector3fc> lightAtModelPoint) implements VertexConsumer {
    private static final int VERTEX_INTS = 8;

    @Override
    public void putBulkData(
        PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha, int[] lights, int overlay, boolean readAlpha
    ) {
        float diffuse = shading.diffuseLight(pose.normal().transform(new Vector3f(quad.getDirection().step())), quad.isShade());
        float[] shaded = new float[brightness.length];
        for (int vertex = 0; vertex < brightness.length; vertex++) shaded[vertex] = brightness[vertex] * diffuse;
        int[] vertices = quad.getVertices();
        int[] relit = new int[lights.length];
        for (int vertex = 0; vertex < relit.length; vertex++) {
            int at = vertex * VERTEX_INTS;
            relit[vertex] = lightAtModelPoint.applyAsInt(
                new Vector3f(Float.intBitsToFloat(vertices[at]), Float.intBitsToFloat(vertices[at + 1]), Float.intBitsToFloat(vertices[at + 2]))
            );
        }
        target.putBulkData(pose, quad, shaded, red, green, blue, alpha, relit, overlay, readAlpha);
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        target.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        target.setColor(red, green, blue, alpha);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        target.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        target.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        target.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        target.setNormal(x, y, z);
        return this;
    }
}
