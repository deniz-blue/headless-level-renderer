package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

public final class HeadlessLevelRenderer implements AutoCloseable {
    private static final int LIGHTMAP_SAMPLER = 2;
    private static final float RENDER_DISTANCE = SectionMeshes.DISTANCE_IN_CHUNKS * 16.0F;
    private static final float SKY_DISC_HEIGHT = 16.0F;
    private static final float SKY_DISC_RADIUS = 512.0F;
    private static final ResourceLocation END_SKY = ResourceLocation.withDefaultNamespace("textures/environment/end_sky.png");
    private static final int END_SKY_TINT = 0xFF282828;
    private static final Quaternionf[] END_SKY_FACES = {
        new Quaternionf(), Axis.XP.rotationDegrees(90.0F), Axis.XP.rotationDegrees(-90.0F),
        Axis.XP.rotationDegrees(180.0F), Axis.ZP.rotationDegrees(90.0F), Axis.ZP.rotationDegrees(-90.0F)
    };

    private final TextureTarget target;
    private final DynamicTexture lightmap;
    private final ByteBufferBuilder skyVertices = new ByteBufferBuilder(1024);

    private record UploadedSection(SectionPos pos, Map<RenderType, VertexBuffer> layers) {
    }

    public HeadlessLevelRenderer() {
        RenderSystem.assertOnRenderThread();
        target = new TextureTarget(1, 1, true, Minecraft.ON_OSX);
        lightmap = new DynamicTexture(LevelLighting.LIGHT_LEVELS, LevelLighting.LIGHT_LEVELS, false);
        lightmap.bind();
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    public NativeImage draw(SectionMeshes meshes) {
        RenderSystem.assertOnRenderThread();
        if (meshes.width != target.width || meshes.height != target.height) target.resize(meshes.width, meshes.height, Minecraft.ON_OSX);
        writeLightmap(meshes.lighting);
        Matrix4f projection = SectionMeshes.projection(meshes.width, meshes.height);
        Matrix4f modelView = SectionMeshes.modelView(meshes.camera);
        Vec3 camera = new Vec3(meshes.camera.x(), meshes.camera.y(), meshes.camera.z());
        List<UploadedSection> uploaded = new ArrayList<>();
        try {
            upload(meshes, uploaded);
            RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
            Vec3 fog = meshes.sky.fogColour();
            RenderSystem.setShaderFogColor((float) fog.x, (float) fog.y, (float) fog.z);
            target.setClearColor((float) fog.x, (float) fog.y, (float) fog.z, 1.0F);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            drawSky(meshes.sky, modelView);
            useTerrainFog(meshes.sky);
            RenderSystem.enableCull();
            Comparator<UploadedSection> nearestFirst = Comparator.comparingDouble(section -> section.pos().center().distToCenterSqr(camera));
            for (RenderType layer : RenderType.chunkBufferLayers()) {
                uploaded.sort(layer == RenderType.translucent() ? nearestFirst.reversed() : nearestFirst);
                drawLayer(layer, uploaded, camera, modelView, projection);
            }
            NativeImage image = Screenshot.takeScreenshot(target);
            target.unbindWrite();
            FogRenderer.setupNoFog();
            return image;
        } finally {
            uploaded.forEach(section -> section.layers().values().forEach(VertexBuffer::close));
        }
    }

    @Override
    public void close() {
        skyVertices.close();
        lightmap.close();
        target.destroyBuffers();
    }

    private void drawSky(LevelSky sky, Matrix4f modelView) {
        if (sky.thickFog() || sky.type() == DimensionSpecialEffects.SkyType.NONE) return;
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(modelView);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.depthMask(false);
        try {
            if (sky.type() == DimensionSpecialEffects.SkyType.END) drawEndSky();
            else drawSkyDisc(sky.skyColour());
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private void drawSkyDisc(Vec3 colour) {
        RenderSystem.setShaderFogStart(0.0F);
        RenderSystem.setShaderFogEnd(RENDER_DISTANCE);
        RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor((float) colour.x, (float) colour.y, (float) colour.z, 1.0F);
        BufferBuilder disc = new BufferBuilder(skyVertices, VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
        disc.addVertex(0.0F, SKY_DISC_HEIGHT, 0.0F);
        for (int degrees = -180; degrees <= 180; degrees += 45) {
            float radians = degrees * Mth.DEG_TO_RAD;
            disc.addVertex(SKY_DISC_RADIUS * Mth.cos(radians), SKY_DISC_HEIGHT, SKY_DISC_RADIUS * Mth.sin(radians));
        }
        BufferUploader.drawWithShader(disc.buildOrThrow());
    }

    private void drawEndSky() {
        RenderSystem.enableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, END_SKY);
        for (Quaternionf face : END_SKY_FACES) {
            Matrix4f rotation = new Matrix4f().rotation(face);
            BufferBuilder quad = new BufferBuilder(skyVertices, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            quad.addVertex(rotation, -100.0F, -100.0F, -100.0F).setUv(0.0F, 0.0F).setColor(END_SKY_TINT);
            quad.addVertex(rotation, -100.0F, -100.0F, 100.0F).setUv(0.0F, 16.0F).setColor(END_SKY_TINT);
            quad.addVertex(rotation, 100.0F, -100.0F, 100.0F).setUv(16.0F, 16.0F).setColor(END_SKY_TINT);
            quad.addVertex(rotation, 100.0F, -100.0F, -100.0F).setUv(16.0F, 0.0F).setColor(END_SKY_TINT);
            BufferUploader.drawWithShader(quad.buildOrThrow());
        }
    }

    // FogRenderer.setupFog for FOG_TERRAIN with the camera in air.
    private static void useTerrainFog(LevelSky sky) {
        if (sky.thickFog()) {
            RenderSystem.setShaderFogStart(RENDER_DISTANCE * 0.05F);
            RenderSystem.setShaderFogEnd(Math.min(RENDER_DISTANCE, 192.0F) * 0.5F);
            RenderSystem.setShaderFogShape(FogShape.SPHERE);
        } else {
            RenderSystem.setShaderFogStart(RENDER_DISTANCE - Mth.clamp(RENDER_DISTANCE / 10.0F, 4.0F, 64.0F));
            RenderSystem.setShaderFogEnd(RENDER_DISTANCE);
            RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        }
    }

    private void writeLightmap(LevelLighting lighting) {
        NativeImage pixels = lightmap.getPixels();
        for (int sky = 0; sky < LevelLighting.LIGHT_LEVELS; sky++) {
            for (int block = 0; block < LevelLighting.LIGHT_LEVELS; block++) {
                pixels.setPixelRGBA(block, sky, lighting.lightmapAbgr()[sky * LevelLighting.LIGHT_LEVELS + block]);
            }
        }
        lightmap.upload();
    }

    private static void upload(SectionMeshes meshes, List<UploadedSection> uploaded) {
        for (SectionMeshes.Section section : meshes.sections) {
            Map<RenderType, VertexBuffer> layers = new HashMap<>();
            uploaded.add(new UploadedSection(section.pos(), layers));
            for (Map.Entry<RenderType, MeshData> layer : section.results().renderedLayers.entrySet()) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                layers.put(layer.getKey(), buffer);
                buffer.bind();
                buffer.upload(layer.getValue());
            }
        }
        VertexBuffer.unbind();
    }

    private void drawLayer(RenderType layer, List<UploadedSection> order, Vec3 camera, Matrix4f modelView, Matrix4f projection) {
        layer.setupRenderState();
        RenderSystem.setShaderTexture(LIGHTMAP_SAMPLER, lightmap.getId());
        ShaderInstance shader = RenderSystem.getShader();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        shader.apply();
        Uniform sectionOffset = shader.CHUNK_OFFSET;
        for (UploadedSection section : order) {
            VertexBuffer buffer = section.layers().get(layer);
            if (buffer == null) continue;
            BlockPos origin = section.pos().origin();
            if (sectionOffset != null) {
                sectionOffset.set((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z));
                sectionOffset.upload();
            }
            buffer.bind();
            buffer.draw();
        }
        if (sectionOffset != null) sectionOffset.set(0.0F, 0.0F, 0.0F);
        shader.clear();
        VertexBuffer.unbind();
        layer.clearRenderState();
    }
}
