package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelViewOptions;
import com.mojang.blaze3d.pipeline.RenderCall;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

record EntityMeshes(Vec3 camera, List<Mesh> meshes) implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<Entity> FAILED_ENTITIES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<BlockEntity> FAILED_BLOCK_ENTITIES = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<ResourceLocation> LOGGED_FAILING_TYPES = ConcurrentHashMap.newKeySet();
    private static final Queue<RenderCall> TEXTURE_UPLOADS = new ConcurrentLinkedQueue<>();

    record Mesh(RenderType type, MeshData data, ByteBufferBuilder memory) {
    }

    static EntityMeshes tessellate(ViewColumns columns, CameraPose camera, int width, int height, LevelViewOptions options, float partialTick, SubLevelPlots plots) {
        Minecraft minecraft = Minecraft.getInstance();
        Frustum cullingFrustum = minecraft.levelRenderer == null ? null : minecraft.levelRenderer.cullingFrustum;
        net.minecraft.client.Camera entityCamera = minecraft.getEntityRenderDispatcher().camera;
        Entity crosshairEntity = minecraft.getEntityRenderDispatcher().crosshairPickEntity;
        net.minecraft.client.Camera blockEntityCamera = minecraft.getBlockEntityRenderDispatcher().camera;
        try (ServerViewClient client = new ServerViewClient(columns.level())) {
            while (true) {
                EntityMeshes meshes = LevelViewDrawing.callWithEntityLight(
                    FaceShading.of(columns.level()), () -> tessellateUnlessSomethingFails(columns, camera, width, height, options, partialTick, plots, client)
                );
                if (meshes != null) return meshes;
            }
        } finally {
            if (!RenderSystem.isOnRenderThread()) takeTextureUploads();
            if (minecraft.levelRenderer != null) minecraft.levelRenderer.cullingFrustum = cullingFrustum;
            minecraft.getEntityRenderDispatcher().camera = entityCamera;
            minecraft.getEntityRenderDispatcher().crosshairPickEntity = crosshairEntity;
            minecraft.getBlockEntityRenderDispatcher().camera = blockEntityCamera;
        }
    }

    static void runTextureUploads() {
        RenderSystem.assertOnRenderThread();
        RenderCall uploads;
        while ((uploads = TEXTURE_UPLOADS.poll()) != null) uploads.execute();
    }

    @Override
    public void close() {
        for (Mesh mesh : meshes) {
            mesh.data().close();
            mesh.memory().close();
        }
    }

    // Off the render thread, vanilla queues texture binds and uploads (font glyphs among them) with
    // RenderSystem.recordRenderCall; an upload goes to whichever texture is bound when it runs.
    private static void takeTextureUploads() {
        List<RenderCall> calls = new ArrayList<>();
        RenderCall call;
        while ((call = RenderSystem.recordingQueue.poll()) != null) calls.add(call);
        if (!calls.isEmpty()) TEXTURE_UPLOADS.add(() -> calls.forEach(RenderCall::execute));
    }

    private static @Nullable EntityMeshes tessellateUnlessSomethingFails(
        ViewColumns viewColumns, CameraPose camera, int width, int height, LevelViewOptions options, float partialTick, SubLevelPlots plots,
        ServerViewClient client
    ) {
        Level level = viewColumns.level();
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher entityRenderers = minecraft.getEntityRenderDispatcher();
        BlockEntityRenderDispatcher blockEntityRenderers = minecraft.getBlockEntityRenderDispatcher();
        Vec3 eye = new Vec3(camera.x(), camera.y(), camera.z());
        DispatcherCamera dispatcherCamera = new DispatcherCamera(level, new PosedMinecraftCamera(camera), plots, entityRenderers, blockEntityRenderers, client);
        Frustum frustum = LevelCameraRenderer.frustum(camera, options, width, height);
        // Mods' renderers cull against the level renderer's frustum, which only LevelRenderer.renderLevel sets and noRender skips.
        if (minecraft.levelRenderer != null) minecraft.levelRenderer.cullingFrustum = frustum;
        ChunkPos centre = new ChunkPos(BlockPos.containing(eye));
        int distance = options.distanceInChunks();
        MeshCollector buffers = new MeshCollector();
        PoseStack pose = new PoseStack();
        AABB area = new AABB(
            (centre.x - distance) * 16, level.getMinBuildHeight(), (centre.z - distance) * 16,
            (centre.x + distance + 1) * 16, level.getMaxBuildHeight(), (centre.z + distance + 1) * 16
        );
        boolean somethingFailed = false;
        for (Entity found : viewColumns.entities(area)) {
            Entity entity = found instanceof ServerPlayer player ? ServerViewPlayer.copyOf(player) : found;
            if (FAILED_ENTITIES.contains(found) || entityRenderers.getRenderer(entity) == null) continue;
            if (entity.getBoundingBox().contains(eye)) continue;
            try {
                BlockPos origin = entity.blockPosition();
                dispatcherCamera.prepareFor(origin);
                boolean visible = plots.at(origin) == null
                    ? entityRenderers.shouldRender(entity, frustum, eye.x, eye.y, eye.z)
                    : frustum.isVisible(plots.worldBox(origin, entity.getBoundingBox()));
                if (!visible) continue;
                double x = Mth.lerp(partialTick, entity.xOld, entity.getX()) - origin.getX();
                double y = Mth.lerp(partialTick, entity.yOld, entity.getY()) - origin.getY();
                double z = Mth.lerp(partialTick, entity.zOld, entity.getZ()) - origin.getZ();
                float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
                pose.pushPose();
                pose.mulPose(plots.cameraRelative(eye, origin));
                entityRenderers.render(entity, x, y, z, yaw, partialTick, pose, buffers, entityRenderers.getPackedLightCoords(entity, partialTick));
                pose.popPose();
            } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e) {
                FAILED_ENTITIES.add(found);
                logFirstFailure(EntityType.getKey(entity.getType()), entity, e);
                somethingFailed = true;
                buffers.discard();
                buffers = new MeshCollector();
                pose = new PoseStack();
            }
        }
        LongList columns = new LongArrayList();
        for (int chunkX = centre.x - distance; chunkX <= centre.x + distance; chunkX++) {
            for (int chunkZ = centre.z - distance; chunkZ <= centre.z + distance; chunkZ++) columns.add(ChunkPos.asLong(chunkX, chunkZ));
        }
        columns.addAll(plots.columns());
        for (long column : columns) {
            LevelChunk chunk = viewColumns.chunk(ChunkPos.getX(column), ChunkPos.getZ(column));
            if (chunk == null) continue;
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (FAILED_BLOCK_ENTITIES.contains(blockEntity)) continue;
                var renderer = blockEntityRenderers.getRenderer(blockEntity);
                if (renderer == null) continue;
                BlockPos pos = blockEntity.getBlockPos();
                try {
                    if (!frustum.isVisible(plots.worldBox(pos, renderer.getRenderBoundingBox(blockEntity)))) continue;
                    dispatcherCamera.prepareFor(pos);
                    pose.pushPose();
                    pose.mulPose(plots.cameraRelative(eye, pos));
                    blockEntityRenderers.render(blockEntity, partialTick, pose, buffers);
                    pose.popPose();
                } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e) {
                    FAILED_BLOCK_ENTITIES.add(blockEntity);
                    logFirstFailure(BlockEntityType.getKey(blockEntity.getType()), blockEntity.getBlockState() + " at " + pos, e);
                    somethingFailed = true;
                    buffers.discard();
                    buffers = new MeshCollector();
                    pose = new PoseStack();
                }
            }
        }
        if (somethingFailed) {
            buffers.discard();
            return null;
        }
        return new EntityMeshes(eye, buffers.build());
    }

    private static void logFirstFailure(@Nullable ResourceLocation type, Object drawn, Throwable failure) {
        if (type != null && LOGGED_FAILING_TYPES.add(type)) {
            LOGGER.error("Drawing {} failed; level views leave it out from now on, and do not log further {} that fail", drawn, type, failure);
        }
    }

    private static final class DispatcherCamera {
        private static final Object WORLD = new Object();
        private final Level level;
        private final PosedMinecraftCamera worldView;
        private final SubLevelPlots plots;
        private final EntityRenderDispatcher entityRenderers;
        private final BlockEntityRenderDispatcher blockEntityRenderers;
        private final ServerViewClient client;
        private @Nullable Object preparedFor;

        DispatcherCamera(
            Level level, PosedMinecraftCamera worldView, SubLevelPlots plots, EntityRenderDispatcher entityRenderers,
            BlockEntityRenderDispatcher blockEntityRenderers, ServerViewClient client
        ) {
            this.level = level;
            this.worldView = worldView;
            this.plots = plots;
            this.entityRenderers = entityRenderers;
            this.blockEntityRenderers = blockEntityRenderers;
            this.client = client;
        }

        void prepareFor(BlockPos pos) {
            SubLevelPlot plot = plots.at(pos);
            Object frame = plot == null ? WORLD : plot;
            if (frame == preparedFor) return;
            preparedFor = frame;
            PosedMinecraftCamera view = plots.viewFrom(pos, worldView);
            entityRenderers.prepare(level, view, null);
            blockEntityRenderers.prepare(level, view, null);
            client.lookFrom(view);
        }
    }

    private static final class MeshCollector implements MultiBufferSource {
        private final Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        private final Map<RenderType, ByteBufferBuilder> memory = new LinkedHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return builders.computeIfAbsent(type, ignored -> {
                ByteBufferBuilder bytes = new ByteBufferBuilder(type.bufferSize());
                memory.put(type, bytes);
                return new BufferBuilder(bytes, type.mode(), type.format());
            });
        }

        List<Mesh> build() {
            List<Mesh> meshes = new ArrayList<>();
            builders.forEach((type, builder) -> {
                ByteBufferBuilder bytes = memory.get(type);
                MeshData data = builder.build();
                if (data == null) {
                    bytes.close();
                    return;
                }
                if (type.sortOnUpload()) data.sortQuads(bytes, VertexSorting.DISTANCE_TO_ORIGIN);
                meshes.add(new Mesh(type, data, bytes));
            });
            return meshes;
        }

        void discard() {
            memory.values().forEach(ByteBufferBuilder::close);
        }
    }
}
