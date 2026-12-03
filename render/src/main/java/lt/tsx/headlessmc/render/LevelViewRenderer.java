package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.Image;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.particle.ParticleRenderType;
import java.util.function.Predicate;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.joml.Vector3f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;

public final class LevelViewRenderer implements AutoCloseable {
    private static final float NEAR_PLANE = 0.05F;
    private static @Nullable TextureTarget drawingInto;
    private static final String SHADE_BY_WORLD_DIRECTION = "SableEnableNormalLighting";
    private static final double RESORT_AFTER_BLOCKS = 1.0;
    private static final int RESORTED_SECTIONS = 15;
    private static final float SKY_DISC_HEIGHT = 16.0F;
    private static final float SKY_DISC_RADIUS = 512.0F;
    private static final ResourceLocation END_SKY = ResourceLocation.withDefaultNamespace("textures/environment/end_sky.png");
    private static final int END_SKY_TINT = 0xFF282828;
    private static final Quaternionf[] END_SKY_FACES = {
        new Quaternionf(), Axis.XP.rotationDegrees(90.0F), Axis.XP.rotationDegrees(-90.0F),
        Axis.XP.rotationDegrees(180.0F), Axis.ZP.rotationDegrees(90.0F), Axis.ZP.rotationDegrees(-90.0F)
    };

    private final TextureTarget target;
    private final LevelViewOptions options;
    private final ByteBufferBuilder skyVertices = new ByteBufferBuilder(1024);
    private final ByteBufferBuilder sortedIndices = new ByteBufferBuilder(RenderType.translucent().bufferSize());
    private final Long2ObjectMap<UploadedSection> sections = new Long2ObjectOpenHashMap<>();
    private final FrameReadback readback = new FrameReadback();
    private @Nullable Vec3 lastSortedFrom;
    private Map<RenderType, VertexBuffer> entityBuffers = new LinkedHashMap<>();
    private Vec3 entitiesTessellatedFrom = Vec3.ZERO;

    private record UploadedSection(SectionPos pos, long version, Map<RenderType, VertexBuffer> layers, MeshData.@Nullable SortState sortState) {
        private void close() {
            layers.values().forEach(VertexBuffer::close);
        }
    }

    LevelViewRenderer(int width, int height, LevelViewOptions options) {
        RenderSystem.assertOnRenderThread();
        this.options = options;
        target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
    }

    static Matrix4f projection(LevelViewOptions options, int width, int height) {
        return new Matrix4f().perspective((float) Math.toRadians(options.fieldOfView()), (float) width / height, NEAR_PLANE, options.distanceInBlocks() * 4.0F);
    }

    static Matrix4f modelView(Camera camera) {
        Quaternionf rotation = new Quaternionf().rotationYXZ((float) Math.PI - (float) Math.toRadians(camera.yaw()), (float) -Math.toRadians(camera.pitch()), 0.0F);
        return new Matrix4f().rotation(rotation.conjugate());
    }

    static Frustum frustum(Camera camera, LevelViewOptions options, int width, int height) {
        Frustum frustum = new Frustum(modelView(camera), projection(options, width, height));
        frustum.prepare(camera.x(), camera.y(), camera.z());
        return frustum;
    }

    static final double SECTION_REACH = 14.0;

    static boolean isVisible(Frustum frustum, SectionPos section) {
        BlockPos origin = section.origin();
        return frustum.isVisible(new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16));
    }

    static VertexSorting sortingFrom(Vec3 eye, SectionPos section) {
        BlockPos origin = section.origin();
        return VertexSorting.byDistance((float) (eye.x - origin.getX()), (float) (eye.y - origin.getY()), (float) (eye.z - origin.getZ()));
    }

    void upload(MeshedSection meshed) {
        long key = meshed.pos().asLong();
        UploadedSection old = sections.get(key);
        if (old != null && old.version() > meshed.version()) return;
        if (old != null) {
            old.close();
            sections.remove(key);
        }
        if (meshed.results() == null || meshed.results().renderedLayers.isEmpty()) return;
        Map<RenderType, VertexBuffer> layers = new HashMap<>();
        LevelViewDrawing.run(() -> {
            for (Map.Entry<RenderType, MeshData> layer : meshed.results().renderedLayers.entrySet()) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                layers.put(layer.getKey(), buffer);
                buffer.bind();
                buffer.upload(layer.getValue());
            }
            VertexBuffer.unbind();
        });
        sections.put(key, new UploadedSection(meshed.pos(), meshed.version(), layers, meshed.results().transparencyState));
    }

    void forgetSectionsOutside(SectionPos centre, int distanceInChunks, SubLevelPlots plots) {
        sections.values().removeIf(section -> {
            boolean outside = plots.at(section.pos()) == null && Math.max(Math.abs(section.pos().x() - centre.x()), Math.abs(section.pos().z() - centre.z())) > distanceInChunks;
            if (outside) section.close();
            return outside;
        });
    }

    void uploadEntities(EntityMeshes meshes) {
        EntityMeshes.runTextureUploads();
        Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();
        LevelViewDrawing.run(() -> {
            for (EntityMeshes.Mesh mesh : meshes.meshes()) {
                VertexBuffer buffer = entityBuffers.remove(mesh.type());
                if (buffer == null) buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                buffer.bind();
                buffer.upload(mesh.data());
                mesh.memory().close();
                buffers.put(mesh.type(), buffer);
            }
            VertexBuffer.unbind();
        });
        entityBuffers.values().forEach(VertexBuffer::close);
        entityBuffers = buffers;
        entitiesTessellatedFrom = meshes.camera();
    }

    public static int screenWidth(@Nullable Window window) {
        return drawingInto != null ? drawingInto.width : window.getWidth();
    }

    public static int screenHeight(@Nullable Window window) {
        return drawingInto != null ? drawingInto.height : window.getHeight();
    }

    void draw(Camera camera, LevelLighting lighting, LevelSky sky, @Nullable FarTerrain farTerrain, SubLevelPlots plots, ViewParticles particles, Consumer<Image> receiver) {
        RenderSystem.assertOnRenderThread();
        int[] gameLightmap = readLightmap();
        int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        drawingInto = target;
        try {
            LevelViewDrawing.run(() -> drawInto(camera, lighting, sky, farTerrain, plots, particles, receiver));
        } finally {
            drawingInto = null;
            restoreLightmap(gameLightmap);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        }
    }

    private static int[] readLightmap() {
        NativeImage pixels = Minecraft.getInstance().gameRenderer.lightTexture().lightPixels;
        int[] abgr = new int[LevelLighting.LIGHT_LEVELS * LevelLighting.LIGHT_LEVELS];
        for (int sky = 0; sky < LevelLighting.LIGHT_LEVELS; sky++) {
            for (int block = 0; block < LevelLighting.LIGHT_LEVELS; block++) abgr[sky * LevelLighting.LIGHT_LEVELS + block] = pixels.getPixelRGBA(block, sky);
        }
        return abgr;
    }

    private static void restoreLightmap(int[] pixels) {
        LightTexture lightmap = Minecraft.getInstance().gameRenderer.lightTexture();
        for (int sky = 0; sky < LevelLighting.LIGHT_LEVELS; sky++) {
            for (int block = 0; block < LevelLighting.LIGHT_LEVELS; block++) {
                lightmap.lightPixels.setPixelRGBA(block, sky, pixels[sky * LevelLighting.LIGHT_LEVELS + block]);
            }
        }
        lightmap.lightTexture.upload();
    }

    private void drawInto(Camera camera, LevelLighting lighting, LevelSky sky, @Nullable FarTerrain farTerrain, SubLevelPlots plots, ViewParticles particles, Consumer<Image> receiver) {
        writeLightmap(lighting);
        Matrix4f projection = projection(options, target.width, target.height);
        Matrix4f modelView = modelView(camera);
        Vec3 eye = new Vec3(camera.x(), camera.y(), camera.z());
        resortTranslucentNear(eye);
        Frustum frustum = frustum(camera, options, target.width, target.height);
        List<UploadedSection> visible = new ArrayList<>();
        for (UploadedSection section : sections.values()) {
            Vec3 centre = plots.worldCentre(section.pos());
            if (plots.at(section.pos()) == null ? isVisible(frustum, section.pos()) : frustum.isVisible(new AABB(centre, centre).inflate(SECTION_REACH))) visible.add(section);
        }
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        Vec3 fog = sky.fogColour();
        RenderSystem.setShaderFogColor((float) fog.x, (float) fog.y, (float) fog.z);
        target.setClearColor((float) fog.x, (float) fog.y, (float) fog.z, 1.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        drawSky(sky, modelView);
        FarTerrainView farTerrainView = new FarTerrainView(camera, options.distanceInChunks(), sky, target, modelView, projection);
        if (farTerrain != null && !sky.thickFog()) FogRenderer.setupNoFog();
        else useTerrainFog(sky);
        RenderSystem.enableCull();
        Comparator<UploadedSection> nearestFirst = Comparator.comparingDouble(section -> section.pos().center().distToCenterSqr(eye));
        for (RenderType layer : RenderType.chunkBufferLayers()) {
            if (farTerrain != null) farTerrain.drawBeforeChunkLayer(layer, farTerrainView);
            if (layer == RenderType.translucent()) {
                drawEntities(lighting, eye, modelView, projection);
                drawParticles(particles, camera, frustum, modelView, type -> !type.isTranslucent());
            }
            visible.sort(layer == RenderType.translucent() ? nearestFirst.reversed() : nearestFirst);
            drawLayer(layer, visible, eye, modelView, projection, plots);
        }
        drawParticles(particles, camera, frustum, modelView, ParticleRenderType::isTranslucent);
        readback.startReading(target, receiver);
        target.unbindWrite();
        FogRenderer.setupNoFog();
    }

    void deliverFinishedFrames(boolean waitForAll) {
        readback.deliverFinished(waitForAll);
    }

    @Override
    public void close() {
        readback.close();
        sections.values().forEach(UploadedSection::close);
        sections.clear();
        entityBuffers.values().forEach(VertexBuffer::close);
        entityBuffers.clear();
        sortedIndices.close();
        skyVertices.close();
        target.destroyBuffers();
    }

    private void resortTranslucentNear(Vec3 eye) {
        if (lastSortedFrom != null && lastSortedFrom.distanceToSqr(eye) < RESORT_AFTER_BLOCKS * RESORT_AFTER_BLOCKS) return;
        lastSortedFrom = eye;
        sections.values().stream()
            .filter(section -> section.sortState() != null && section.layers().containsKey(RenderType.translucent()))
            .sorted(Comparator.comparingDouble(section -> section.pos().center().distToCenterSqr(eye)))
            .limit(RESORTED_SECTIONS)
            .forEach(section -> {
                ByteBufferBuilder.Result indices = section.sortState().buildSortedIndexBuffer(sortedIndices, sortingFrom(eye, section.pos()));
                if (indices == null) return;
                VertexBuffer buffer = section.layers().get(RenderType.translucent());
                buffer.bind();
                buffer.uploadIndexBuffer(indices);
            });
        VertexBuffer.unbind();
    }

    private void drawEntities(LevelLighting lighting, Vec3 eye, Matrix4f modelView, Matrix4f projection) {
        if (entityBuffers.isEmpty()) return;
        if (lighting.constantAmbientLight()) Lighting.setupNetherLevel();
        else Lighting.setupLevel();
        Matrix4f fromTessellationCamera = new Matrix4f(modelView).translate(
            (float) (entitiesTessellatedFrom.x - eye.x), (float) (entitiesTessellatedFrom.y - eye.y), (float) (entitiesTessellatedFrom.z - eye.z)
        );
        entityBuffers.forEach((type, buffer) -> {
            type.setupRenderState();
            ShaderInstance shader = RenderSystem.getShader();
            useUnchangedLightmap(shader);
            buffer.bind();
            buffer.drawWithShader(fromTessellationCamera, projection, shader);
            type.clearRenderState();
        });
        VertexBuffer.unbind();
    }

    private static void drawParticles(ViewParticles particles, Camera camera, Frustum frustum, Matrix4f modelView, Predicate<ParticleRenderType> types) {
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(modelView);
        RenderSystem.applyModelViewMatrix();
        try {
            particles.draw(Minecraft.getInstance().gameRenderer.lightTexture(), new ViewCamera(camera), frustum, types);
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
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
        RenderSystem.setShaderFogEnd(options.distanceInBlocks());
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
    private void useTerrainFog(LevelSky sky) {
        float distance = options.distanceInBlocks();
        if (sky.thickFog()) {
            RenderSystem.setShaderFogStart(distance * 0.05F);
            RenderSystem.setShaderFogEnd(Math.min(distance, 192.0F) * 0.5F);
            RenderSystem.setShaderFogShape(FogShape.SPHERE);
        } else {
            RenderSystem.setShaderFogStart(distance - Mth.clamp(distance / 10.0F, 4.0F, 64.0F));
            RenderSystem.setShaderFogEnd(distance);
            RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        }
    }

    private static void writeLightmap(LevelLighting lighting) {
        LightTexture lightmap = Minecraft.getInstance().gameRenderer.lightTexture();
        NativeImage pixels = lightmap.lightPixels;
        for (int sky = 0; sky < LevelLighting.LIGHT_LEVELS; sky++) {
            for (int block = 0; block < LevelLighting.LIGHT_LEVELS; block++) {
                pixels.setPixelRGBA(block, sky, lighting.lightmapAbgr()[sky * LevelLighting.LIGHT_LEVELS + block]);
            }
        }
        lightmap.lightTexture.upload();
    }

    // Sable rewrites the chunk layer vertex shaders on a client: sky light is scaled by SableSkyLightScale, and
    // SableEnableNormalLighting = 1 shades faces by their world direction, for plot sections that Sable meshes without
    // face shade. These uniforms stay 0 unless Sable's own sub-level renderer sets them.
    private static void useUnchangedLightmap(ShaderInstance shader) {
        setIfPresent(shader, "SableSkyLightScale", 1.0F);
        setIfPresent(shader, "SableShadowsEnabled", 0.0F);
        setIfPresent(shader, SHADE_BY_WORLD_DIRECTION, 0.0F);
    }

    private static void uploadShadeByWorldDirection(ShaderInstance shader, boolean onPlot) {
        Uniform found = shader.getUniform(SHADE_BY_WORLD_DIRECTION);
        if (found == null) return;
        found.set(onPlot ? 1.0F : 0.0F);
        found.upload();
    }

    private static void setIfPresent(ShaderInstance shader, String uniform, float value) {
        Uniform found = shader.getUniform(uniform);
        if (found != null) found.set(value);
    }

    private void drawLayer(RenderType layer, List<UploadedSection> order, Vec3 eye, Matrix4f modelView, Matrix4f projection, SubLevelPlots plots) {
        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        useUnchangedLightmap(shader);
        shader.apply();
        Uniform sectionOffset = shader.CHUNK_OFFSET;
        Uniform sectionModelView = shader.MODEL_VIEW_MATRIX;
        boolean placedOnPlot = false;
        for (UploadedSection section : order) {
            VertexBuffer buffer = section.layers().get(layer);
            if (buffer == null) continue;
            BlockPos origin = section.pos().origin();
            SubLevelPlot plot = plots.at(section.pos());
            Vector3f offset = new Vector3f();
            if (plot != null && sectionModelView != null) {
                sectionModelView.set(new Matrix4f(modelView).mul(plot.cameraRelative(eye, origin)));
                sectionModelView.upload();
                if (!placedOnPlot) uploadShadeByWorldDirection(shader, true);
                placedOnPlot = true;
            } else {
                if (placedOnPlot) {
                    sectionModelView.set(modelView);
                    sectionModelView.upload();
                    uploadShadeByWorldDirection(shader, false);
                    placedOnPlot = false;
                }
                offset.set((float) (origin.getX() - eye.x), (float) (origin.getY() - eye.y), (float) (origin.getZ() - eye.z));
            }
            if (sectionOffset != null) {
                sectionOffset.set(offset);
                sectionOffset.upload();
            }
            buffer.bind();
            buffer.draw();
        }
        if (placedOnPlot) {
            sectionModelView.set(modelView);
            uploadShadeByWorldDirection(shader, false);
        }
        if (sectionOffset != null) sectionOffset.set(0.0F, 0.0F, 0.0F);
        shader.clear();
        VertexBuffer.unbind();
        layer.clearRenderState();
    }
}
