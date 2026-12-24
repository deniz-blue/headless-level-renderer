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
import net.minecraft.core.SectionPos;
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
        try (Tessellation tessellation = new Tessellation(columns, camera, width, height, options, partialTick, plots)) {
            return tessellation.continueFor(Long.MAX_VALUE);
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

    static final class Tessellation implements AutoCloseable {
        private final ViewColumns columns;
        private final float partialTick;
        private final SubLevelPlots plots;
        private final CameraPose camera;
        private final LevelViewOptions options;
        private final Vec3 eye;
        private final Frustum frustum;
        private @Nullable List<Entity> entities;
        private @Nullable List<BlockEntity> blockEntities;
        private MeshCollector buffers = new MeshCollector();
        private PoseStack pose = new PoseStack();
        private int next;
        private boolean somethingFailed;
        private boolean closed;

        Tessellation(ViewColumns columns, CameraPose camera, int width, int height, LevelViewOptions options, float partialTick, SubLevelPlots plots) {
            this.columns = columns;
            this.camera = camera;
            this.options = options;
            this.partialTick = partialTick;
            this.plots = plots;
            eye = new Vec3(camera.x(), camera.y(), camera.z());
            frustum = LevelCameraRenderer.frustum(camera, options, width, height);
        }

        synchronized @Nullable EntityMeshes continueFor(long nanos) {
            if (closed) return null;
            long start = System.nanoTime();
            Minecraft minecraft = Minecraft.getInstance();
            Frustum cullingFrustum = minecraft.levelRenderer == null ? null : minecraft.levelRenderer.cullingFrustum;
            net.minecraft.client.Camera entityCamera = minecraft.getEntityRenderDispatcher().camera;
            Entity crosshairEntity = minecraft.getEntityRenderDispatcher().crosshairPickEntity;
            net.minecraft.client.Camera blockEntityCamera = minecraft.getBlockEntityRenderDispatcher().camera;
            try (ServerViewClient client = new ServerViewClient(columns.level())) {
                return LevelViewDrawing.callWithEntityLight(FaceShading.of(columns.level()), () -> drawMore(start, nanos, client));
            } finally {
                if (!RenderSystem.isOnRenderThread()) takeTextureUploads();
                if (minecraft.levelRenderer != null) minecraft.levelRenderer.cullingFrustum = cullingFrustum;
                minecraft.getEntityRenderDispatcher().camera = entityCamera;
                minecraft.getEntityRenderDispatcher().crosshairPickEntity = crosshairEntity;
                minecraft.getBlockEntityRenderDispatcher().camera = blockEntityCamera;
            }
        }

        @Override
        public synchronized void close() {
            if (closed) return;
            closed = true;
            buffers.discard();
        }

        private @Nullable EntityMeshes drawMore(long start, long nanos, ServerViewClient client) {
            Level level = columns.level();
            Minecraft minecraft = Minecraft.getInstance();
            EntityRenderDispatcher entityRenderers = minecraft.getEntityRenderDispatcher();
            BlockEntityRenderDispatcher blockEntityRenderers = minecraft.getBlockEntityRenderDispatcher();
            DispatcherCamera dispatcherCamera = new DispatcherCamera(level, new PosedMinecraftCamera(camera), plots, entityRenderers, blockEntityRenderers, client);
            // Mods' renderers cull against the level renderer's frustum, which only LevelRenderer.renderLevel sets and noRender skips.
            if (minecraft.levelRenderer != null) minecraft.levelRenderer.cullingFrustum = frustum;
            if (entities == null) findWhatToDraw();
            do {
                if (next < entities.size()) {
                    draw(entities.get(next++), entityRenderers, dispatcherCamera);
                } else if (next < entities.size() + blockEntities.size()) {
                    draw(blockEntities.get(next++ - entities.size()), blockEntityRenderers, dispatcherCamera);
                } else if (somethingFailed) {
                    startOver();
                } else {
                    EntityMeshes meshes = new EntityMeshes(eye, buffers.build());
                    closed = true;
                    return meshes;
                }
            } while (System.nanoTime() - start < nanos);
            return null;
        }

        private void findWhatToDraw() {
            Level level = columns.level();
            ChunkPos centre = new ChunkPos(BlockPos.containing(eye));
            int distance = options.distanceInChunks();
            AABB area = new AABB(
                (centre.x - distance) * 16, level.getMinBuildHeight(), (centre.z - distance) * 16,
                (centre.x + distance + 1) * 16, level.getMaxBuildHeight(), (centre.z + distance + 1) * 16
            );
            entities = columns.entities(area);
            blockEntities = new ArrayList<>();
            LongList inRange = new LongArrayList();
            for (int chunkX = centre.x - distance; chunkX <= centre.x + distance; chunkX++) {
                for (int chunkZ = centre.z - distance; chunkZ <= centre.z + distance; chunkZ++) inRange.add(ChunkPos.asLong(chunkX, chunkZ));
            }
            inRange.addAll(plots.columns());
            for (long column : inRange) {
                LevelChunk chunk = columns.chunk(ChunkPos.getX(column), ChunkPos.getZ(column));
                if (chunk != null) blockEntities.addAll(chunk.getBlockEntities().values());
            }
        }

        // A renderer that fails leaves a buffer half written, so everything is drawn again without it.
        private void startOver() {
            buffers.discard();
            buffers = new MeshCollector();
            pose = new PoseStack();
            next = 0;
            somethingFailed = false;
        }

        private void draw(Entity found, EntityRenderDispatcher entityRenderers, DispatcherCamera dispatcherCamera) {
            Entity entity = found instanceof ServerPlayer player ? ServerViewPlayer.copyOf(player) : found;
            if (FAILED_ENTITIES.contains(found) || entityRenderers.getRenderer(entity) == null) return;
            if (entity.getBoundingBox().contains(eye)) return;
            try {
                BlockPos origin = entity.blockPosition();
                dispatcherCamera.prepareFor(origin);
                boolean visible = plots.at(origin) == null
                    ? entityRenderers.shouldRender(entity, frustum, eye.x, eye.y, eye.z)
                    : frustum.isVisible(plots.worldBox(origin, entity.getBoundingBox()));
                if (!visible) return;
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
                next = Integer.MAX_VALUE;
            }
        }

        private @Nullable BlockEntity blockEntityNowAt(BlockPos pos) {
            LevelChunk chunk = columns.chunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
            return chunk == null ? null : chunk.getBlockEntities().get(pos);
        }

        private void draw(BlockEntity found, BlockEntityRenderDispatcher blockEntityRenderers, DispatcherCamera dispatcherCamera) {
            BlockEntity blockEntity = found.isRemoved() ? blockEntityNowAt(found.getBlockPos()) : found;
            if (blockEntity == null || FAILED_BLOCK_ENTITIES.contains(blockEntity)) return;
            var renderer = blockEntityRenderers.getRenderer(blockEntity);
            if (renderer == null) return;
            BlockPos pos = blockEntity.getBlockPos();
            try {
                if (!frustum.isVisible(plots.worldBox(pos, renderer.getRenderBoundingBox(blockEntity)))) return;
                dispatcherCamera.prepareFor(pos);
                pose.pushPose();
                pose.mulPose(plots.cameraRelative(eye, pos));
                blockEntityRenderers.render(blockEntity, partialTick, pose, buffers);
                pose.popPose();
            } catch (RuntimeException | LinkageError | AssertionError | StackOverflowError e) {
                FAILED_BLOCK_ENTITIES.add(blockEntity);
                logFirstFailure(BlockEntityType.getKey(blockEntity.getType()), blockEntity.getBlockState() + " at " + pos, e);
                somethingFailed = true;
                next = Integer.MAX_VALUE;
            }
        }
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
