package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.LevelViewOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;

final class LevelCameraRenderer implements AutoCloseable {
    private final int width;
    private final int height;
    private final LevelViewOptions options;
    private final RenderTarget target;
    private final Projection projection = new Projection();
    private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("level camera");
    private final GlobalSettingsUniform globals = new GlobalSettingsUniform();
    private final FogRenderer fog = new FogRenderer();
    private final SkyRenderer sky;
    private final GpuSampler terrainSampler;
    private final SubmitNodeStorage submits = new SubmitNodeStorage();
    private final FrameReadback readback = new FrameReadback();

    LevelCameraRenderer(int width, int height, LevelViewOptions options) {
        RenderSystem.assertOnRenderThread();
        this.width = width;
        this.height = height;
        this.options = options;
        target = new TextureTarget("Level camera", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        Minecraft minecraft = Minecraft.getInstance();
        sky = new SkyRenderer(minecraft.getTextureManager(), minecraft.getAtlasManager(), target);
        terrainSampler = RenderSystem.getDevice().createSampler(
            AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, 1, OptionalDouble.empty()
        );
        projection.setupPerspective(CameraProjection.NEAR_PLANE, CameraProjection.farPlane(options), options.fieldOfView(), width, height);
    }

    void draw(Viewpoint viewpoint, LevelEnvironment environment, ExtractedEntities entities, UploadedSections sections, Consumer<Image> receiver) {
        RenderSystem.assertOnRenderThread();
        CameraPose pose = viewpoint.pose();
        Vec3 eye = MinecraftPoses.positionOf(pose);
        Minecraft minecraft = Minecraft.getInstance();
        GameRenderer game = minecraft.gameRenderer;
        GpuDevice device = RenderSystem.getDevice();
        CommandEncoder encoder = device.createCommandEncoder();

        game.lightmap.render(environment.lightmap());
        globals.update(width, height, game.gameRenderState().optionsRenderState.glintStrength, environment.gameTime(), 1.0F, 0, eye, false);
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
        fog.updateBuffer(environment.fog());
        GpuBufferSlice terrainFog = fog.getBuffer(FogRenderer.FogMode.WORLD);
        game.lighting().updateLevel(environment.cardinalLighting());
        Vector4f fogColour = environment.fog().color;
        encoder.clearColorAndDepthTextures(target.getColorTexture(), new Vector4f(fogColour.x, fogColour.y, fogColour.z, 1.0F), target.getDepthTexture(), 0.0);

        CameraRenderState camera = cameraState(pose, environment);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.mul(camera.viewRotationMatrix);
        try {
            if (environment.sky().skybox != DimensionType.Skybox.NONE) sky.render(terrainFog, environment.sky());
            submit(entities, camera);
            try (FeatureRenderDispatcher.PreparedFrame features = game.featureRenderDispatcher().prepareFrame(submits)) {
                ChunkSectionsToRender terrain = terrain(sections, viewpoint, camera);
                RenderSystem.setShaderFog(terrainFog);
                game.lighting().setupFor(Lighting.Entry.LEVEL);
                drawLevel(encoder, terrain, features);
            }
        } finally {
            modelView.popMatrix();
        }

        readback.startReading(target.getColorTexture(), receiver);
        encoder.submit();
        RenderSystem.getDynamicUniforms().reset();
        fog.endFrame();
        game.renderBuffers().endFrame();
    }

    void deliverFinishedFrames(boolean waitForAll) {
        readback.deliverFinished(waitForAll);
    }

    private CameraRenderState cameraState(CameraPose pose, LevelEnvironment environment) {
        CameraRenderState camera = new CameraRenderState();
        camera.initialized = true;
        camera.pos = MinecraftPoses.positionOf(pose);
        camera.blockPos = BlockPos.containing(camera.pos);
        camera.xRot = pose.pitch();
        camera.yRot = pose.yaw();
        camera.orientation = CameraProjection.orientation(pose);
        camera.viewRotationMatrix = CameraProjection.viewRotation(pose);
        camera.projectionMatrix = projection.getMatrix(new Matrix4f());
        camera.depthFar = CameraProjection.farPlane(options);
        camera.cullFrustum = CameraProjection.frustum(pose, options, width, height);
        camera.fogData = environment.fog();
        return camera;
    }

    private void submit(ExtractedEntities entities, CameraRenderState camera) {
        Minecraft minecraft = Minecraft.getInstance();
        PoseStack pose = new PoseStack();
        for (EntityRenderState state : entities.entities()) {
            minecraft.getEntityRenderDispatcher().submit(
                state, camera, state.x - camera.pos.x, state.y - camera.pos.y, state.z - camera.pos.z, pose, submits
            );
        }
        for (BlockEntityRenderState state : entities.blockEntities()) {
            BlockPos at = state.blockPos;
            pose.pushPose();
            pose.translate(at.getX() - camera.pos.x, at.getY() - camera.pos.y, at.getZ() - camera.pos.z);
            minecraft.getBlockEntityRenderDispatcher().submit(state, pose, submits, camera);
            pose.popPose();
        }
        submits.getSubmitsPerOrder().values().forEach(collection -> collection.outline.clear());
    }

    private ChunkSectionsToRender terrain(UploadedSections sections, Viewpoint viewpoint, CameraRenderState camera) {
        Vec3 eye = camera.pos;
        List<UploadedSections.Section> inRange = new ArrayList<>();
        for (UploadedSections.Section section : sections.all()) if (viewpoint.hasInRange(section.pos())) inRange.add(section);
        sections.sortTranslucentNearest(eye, inRange);
        Frustum frustum = camera.cullFrustum;
        List<UploadedSections.Section> visible = new ArrayList<>();
        for (UploadedSections.Section section : inRange) if (isVisible(frustum, section)) visible.add(section);
        visible.sort(Comparator.comparingDouble(section -> Vec3.atCenterOf(section.pos().center()).distanceToSqr(eye)));

        List<DynamicGpuData.ChunkSectionInfo> infos = new ArrayList<>();
        for (UploadedSections.Section section : visible) {
            BlockPos origin = section.pos().origin();
            infos.add(new DynamicGpuData.ChunkSectionInfo(origin.getX(), origin.getY(), origin.getZ(), 1.0F));
        }
        Map<ChunkSectionLayer, List<RenderPass.Draw<GpuBufferSlice[]>>> draws = new EnumMap<>(ChunkSectionLayer.class);
        int largestSharedIndexCount = 0;
        for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            List<RenderPass.Draw<GpuBufferSlice[]>> layerDraws = new ReferenceArrayList<>();
            draws.put(layer, layerDraws);
            for (int i = 0; i < visible.size(); i++) {
                int index = layer.translucent() ? visible.size() - 1 - i : i;
                UploadedSections.Layer mesh = visible.get(index).layer(layer);
                if (mesh == null) continue;
                if (mesh.indices() == null) largestSharedIndexCount = Math.max(largestSharedIndexCount, mesh.indexCount());
                layerDraws.add(new RenderPass.Draw<>(
                    0, mesh.vertices(), mesh.indices(), mesh.indexType(), 0, mesh.indexCount(), 0,
                    (uniforms, uploader) -> uploader.setUniform("ChunkSection", uniforms[index])
                ));
            }
        }
        if (largestSharedIndexCount != 0) {
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(largestSharedIndexCount);
        }
        RenderSystem.resizeAllAutoStorageIndexBuffers();
        GpuTextureView atlas = blockAtlas();
        return new ChunkSectionsToRender.DrawSeparate(
            RenderSystem.getDynamicUniforms().writeTerrainTransform(camera.viewRotationMatrix, atlas.getWidth(0), atlas.getHeight(0)),
            draws,
            largestSharedIndexCount,
            RenderSystem.getDynamicUniforms().writeChunkSections(infos.toArray(DynamicGpuData.ChunkSectionInfo[]::new))
        );
    }

    private static boolean isVisible(Frustum frustum, UploadedSections.Section section) {
        BlockPos origin = section.pos().origin();
        return frustum.isVisible(new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + 16, origin.getY() + 16, origin.getZ() + 16));
    }

    private static GpuTextureView blockAtlas() {
        return Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
    }

    // The order of LevelRenderer.addMainPass without improved transparency.
    private void drawLevel(CommandEncoder encoder, ChunkSectionsToRender terrain, FeatureRenderDispatcher.PreparedFrame features) {
        try (RenderPass pass = encoder.createRenderPass(
            () -> "Level camera", target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty()
        )) {
            RenderSystem.bindDefaultUniforms(pass);
            terrain.renderGroup(ChunkSectionLayerGroup.OPAQUE, pass, terrainSampler, blockAtlas(), false);
            features.executeSolid(pass);
            features.executeTranslucent(pass);
            terrain.renderGroup(ChunkSectionLayerGroup.TRANSLUCENT, pass, terrainSampler, blockAtlas(), false);
            features.executeTranslucentAfterTerrain(pass);
        }
        if (features.hasAnySeeThrough()) {
            RenderPassDescriptor seeThrough = RenderPassDescriptor.builder(() -> "Level camera see through").withColorAttachment(target.getColorTextureView()).build();
            try (RenderPass pass = encoder.createRenderPass(seeThrough)) {
                RenderSystem.bindDefaultUniforms(pass);
                features.executeSeeThrough(pass);
            }
        }
    }

    @Override
    public void close() {
        readback.close();
        sky.close();
        terrainSampler.close();
        fog.close();
        globals.close();
        projectionBuffer.close();
        target.destroyBuffers();
    }
}
