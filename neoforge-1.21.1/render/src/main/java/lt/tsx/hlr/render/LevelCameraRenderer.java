package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.Image;
import lt.tsx.hlr.api.LevelViewOptions;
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
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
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
import net.minecraft.client.renderer.texture.OverlayTexture;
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

public final class LevelCameraRenderer implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> TYPES_THAT_CANNOT_BE_SET_UP = ConcurrentHashMap.newKeySet();
    private static final float NEAR_PLANE = 0.05F;
    private static @Nullable TextureTarget drawingInto;
    private static final String SHADE_BY_WORLD_DIRECTION = "SableEnableNormalLighting";
    private static final float SKY_DISC_HEIGHT = 16.0F;
    private static final float DARK_DISC_HEIGHT = -4.0F;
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
    private final SunMoonAndStars sunMoonAndStars = new SunMoonAndStars();
    private final FrameReadback readback = new FrameReadback();
    private Map<RenderType, VertexBuffer> entityBuffers = new LinkedHashMap<>();
    private Vec3 entitiesTessellatedFrom = Vec3.ZERO;

    LevelCameraRenderer(int width, int height, LevelViewOptions options) {
        RenderSystem.assertOnRenderThread();
        this.options = options;
        target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
    }

    static Matrix4f projection(LevelViewOptions options, int width, int height) {
        return new Matrix4f().perspective((float) Math.toRadians(options.fieldOfView()), (float) width / height, NEAR_PLANE, options.distanceInBlocks() * 4.0F);
    }

    static Matrix4f modelView(CameraPose pose) {
        Quaternionf rotation = new Quaternionf().rotationYXZ((float) Math.PI - (float) Math.toRadians(pose.yaw()), (float) -Math.toRadians(pose.pitch()), 0.0F);
        return new Matrix4f().rotation(rotation.conjugate());
    }

    static Frustum frustum(CameraPose pose, LevelViewOptions options, int width, int height) {
        Frustum frustum = new Frustum(modelView(pose), projection(options, width, height));
        frustum.prepare(pose.x(), pose.y(), pose.z());
        return frustum;
    }

    private static boolean isVisible(Frustum frustum, SectionPos section) {
        BlockPos origin = section.origin();
        return frustum.isVisible(new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16));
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

    void draw(
        Viewpoint viewpoint, LevelLighting lighting, LevelSky sky, @Nullable FarTerrain farTerrain, SubLevelPlots plots, ViewParticles particles,
        UploadedSections sections, Consumer<Image> receiver
    ) {
        RenderSystem.assertOnRenderThread();
        int[] gameLightmap = readLightmap();
        int drawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        drawingInto = target;
        try {
            LevelViewDrawing.run(() -> drawInto(viewpoint, lighting, sky, farTerrain, plots, particles, sections, receiver));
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

    private void drawInto(
        Viewpoint viewpoint, LevelLighting lighting, LevelSky sky, @Nullable FarTerrain farTerrain, SubLevelPlots plots, ViewParticles particles,
        UploadedSections sections, Consumer<Image> receiver
    ) {
        CameraPose camera = viewpoint.pose();
        writeLightmap(lighting);
        Matrix4f projection = projection(options, target.width, target.height);
        Matrix4f modelView = modelView(camera);
        Vec3 eye = MinecraftPoses.positionOf(camera);
        List<UploadedSections.Section> inRange = new ArrayList<>();
        for (UploadedSections.Section section : sections.all()) if (viewpoint.hasInRange(section.pos(), plots)) inRange.add(section);
        sections.sortTranslucentNearest(eye, inRange);
        Frustum frustum = frustum(camera, options, target.width, target.height);
        List<UploadedSections.Section> visible = new ArrayList<>();
        for (UploadedSections.Section section : inRange) {
            if (plots.at(section.pos()) == null ? isVisible(frustum, section.pos()) : viewpoint.mayShow(section.pos(), plots)) visible.add(section);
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
        Comparator<UploadedSections.Section> nearestFirst = Comparator.comparingDouble(section -> section.pos().center().distToCenterSqr(eye));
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
        entityBuffers.values().forEach(VertexBuffer::close);
        entityBuffers.clear();
        skyVertices.close();
        sunMoonAndStars.close();
        target.destroyBuffers();
    }

    private void drawEntities(LevelLighting lighting, Vec3 eye, Matrix4f modelView, Matrix4f projection) {
        if (entityBuffers.isEmpty()) return;
        if (lighting.constantAmbientLight()) Lighting.setupNetherLevel();
        else Lighting.setupLevel();
        Matrix4f fromTessellationCamera = new Matrix4f(modelView).translate(
            (float) (entitiesTessellatedFrom.x - eye.x), (float) (entitiesTessellatedFrom.y - eye.y), (float) (entitiesTessellatedFrom.z - eye.z)
        );
        OverlayTexture overlay = Minecraft.getInstance().gameRenderer.overlayTexture();
        entityBuffers.forEach((type, buffer) -> {
            // MC-236100: entity_smooth_cutout reads the overlay texture but never binds it, so the game draws crystal beams black on some GPUs.
            overlay.setupOverlayColor();
            if (!setUp(type)) return;
            ShaderInstance shader = RenderSystem.getShader();
            useUnchangedLightmap(shader);
            buffer.bind();
            buffer.drawWithShader(fromTessellationCamera, projection, shader);
            type.clearRenderState();
        });
        overlay.teardownOverlayColor();
        VertexBuffer.unbind();
    }

    // A mod's render type can need a client subsystem that never starts on a server, as Veil's shaders do.
    private static boolean setUp(RenderType type) {
        if (TYPES_THAT_CANNOT_BE_SET_UP.contains(type.toString())) return false;
        try {
            type.setupRenderState();
            return true;
        } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e) {
            TYPES_THAT_CANNOT_BE_SET_UP.add(type.toString());
            LOGGER.error("Setting up {} failed; level views leave out what it draws from now on", type, e);
            type.clearRenderState();
            return false;
        }
    }

    private static void drawParticles(ViewParticles particles, CameraPose camera, Frustum frustum, Matrix4f modelView, Predicate<ParticleRenderType> types) {
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(modelView);
        RenderSystem.applyModelViewMatrix();
        try {
            particles.draw(Minecraft.getInstance().gameRenderer.lightTexture(), new PosedMinecraftCamera(camera), frustum, types);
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
            if (sky.type() == DimensionSpecialEffects.SkyType.END) {
                drawEndSky();
            } else {
                drawSkyDisc(sky.skyColour(), SKY_DISC_HEIGHT);
                sunMoonAndStars.draw(sky, modelView, skyVertices);
                if (sky.belowHorizon()) drawSkyDisc(Vec3.ZERO, DARK_DISC_HEIGHT);
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private void drawSkyDisc(Vec3 colour, float height) {
        RenderSystem.setShaderFogStart(0.0F);
        RenderSystem.setShaderFogEnd(options.distanceInBlocks());
        RenderSystem.setShaderFogShape(FogShape.CYLINDER);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor((float) colour.x, (float) colour.y, (float) colour.z, 1.0F);
        BufferBuilder disc = new BufferBuilder(skyVertices, VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
        disc.addVertex(0.0F, height, 0.0F);
        for (int degrees = -180; degrees <= 180; degrees += 45) {
            float radians = degrees * Mth.DEG_TO_RAD;
            disc.addVertex(Math.signum(height) * SKY_DISC_RADIUS * Mth.cos(radians), height, SKY_DISC_RADIUS * Mth.sin(radians));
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

    private void drawLayer(RenderType layer, List<UploadedSections.Section> order, Vec3 eye, Matrix4f modelView, Matrix4f projection, SubLevelPlots plots) {
        layer.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
        useUnchangedLightmap(shader);
        shader.apply();
        Uniform sectionOffset = shader.CHUNK_OFFSET;
        Uniform sectionModelView = shader.MODEL_VIEW_MATRIX;
        boolean placedOnPlot = false;
        for (UploadedSections.Section section : order) {
            VertexBuffer buffer = section.layer(layer);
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
