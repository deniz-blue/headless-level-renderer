package lt.tsx.headlessmc.render;

import com.mojang.blaze3d.pipeline.RenderCall;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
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
import org.slf4j.Logger;

record EntityMeshes(Vec3 camera, List<Mesh> meshes) implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<EntityType<?>> FAILED_ENTITY_TYPES = ConcurrentHashMap.newKeySet();
    private static final Set<BlockEntityType<?>> FAILED_BLOCK_ENTITY_TYPES = ConcurrentHashMap.newKeySet();
    private static final Queue<RenderCall> TEXTURE_UPLOADS = new ConcurrentLinkedQueue<>();

    record Mesh(RenderType type, MeshData data, ByteBufferBuilder memory) {
    }

    static EntityMeshes tessellate(Level level, Camera camera, int width, int height, float partialTick) {
        try {
            while (true) {
                EntityMeshes meshes = tessellateSkippingFailedTypes(level, camera, width, height, partialTick);
                if (meshes != null) return meshes;
            }
        } finally {
            if (!RenderSystem.isOnRenderThread()) takeTextureUploads();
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

    private static EntityMeshes tessellateSkippingFailedTypes(Level level, Camera camera, int width, int height, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        EntityRenderDispatcher entityRenderers = minecraft.getEntityRenderDispatcher();
        BlockEntityRenderDispatcher blockEntityRenderers = minecraft.getBlockEntityRenderDispatcher();
        ViewCamera viewCamera = new ViewCamera(camera);
        entityRenderers.prepare(level, viewCamera, null);
        blockEntityRenderers.prepare(level, viewCamera, null);
        Frustum frustum = LevelViewRenderer.frustum(camera, width, height);
        ChunkPos centre = new ChunkPos(BlockPos.containing(camera.x(), camera.y(), camera.z()));
        int distance = LevelView.DISTANCE_IN_CHUNKS;
        MeshCollector buffers = new MeshCollector();
        PoseStack pose = new PoseStack();
        AABB area = new AABB(
            (centre.x - distance) * 16, level.getMinBuildHeight(), (centre.z - distance) * 16,
            (centre.x + distance + 1) * 16, level.getMaxBuildHeight(), (centre.z + distance + 1) * 16
        );
        for (Entity entity : level.getEntities((Entity) null, area, entity -> true)) {
            if (FAILED_ENTITY_TYPES.contains(entity.getType()) || entityRenderers.getRenderer(entity) == null) continue;
            if (entity.getBoundingBox().contains(camera.x(), camera.y(), camera.z())) continue;
            try {
                if (!entityRenderers.shouldRender(entity, frustum, camera.x(), camera.y(), camera.z())) continue;
                double x = Mth.lerp(partialTick, entity.xOld, entity.getX()) - camera.x();
                double y = Mth.lerp(partialTick, entity.yOld, entity.getY()) - camera.y();
                double z = Mth.lerp(partialTick, entity.zOld, entity.getZ()) - camera.z();
                float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
                entityRenderers.render(entity, x, y, z, yaw, partialTick, pose, buffers, entityRenderers.getPackedLightCoords(entity, partialTick));
            } catch (RuntimeException e) {
                FAILED_ENTITY_TYPES.add(entity.getType());
                LOGGER.error("Drawing {} failed; level views skip {} from now on", entity, EntityType.getKey(entity.getType()), e);
                buffers.discard();
                return null;
            }
        }
        for (int chunkX = centre.x - distance; chunkX <= centre.x + distance; chunkX++) {
            for (int chunkZ = centre.z - distance; chunkZ <= centre.z + distance; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (FAILED_BLOCK_ENTITY_TYPES.contains(blockEntity.getType())) continue;
                    var renderer = blockEntityRenderers.getRenderer(blockEntity);
                    if (renderer == null) continue;
                    try {
                        if (!frustum.isVisible(renderer.getRenderBoundingBox(blockEntity))) continue;
                        BlockPos pos = blockEntity.getBlockPos();
                        pose.pushPose();
                        pose.translate(pos.getX() - camera.x(), pos.getY() - camera.y(), pos.getZ() - camera.z());
                        blockEntityRenderers.render(blockEntity, partialTick, pose, buffers);
                        pose.popPose();
                    } catch (RuntimeException e) {
                        FAILED_BLOCK_ENTITY_TYPES.add(blockEntity.getType());
                        LOGGER.error("Drawing {} at {} failed; level views skip {} from now on", blockEntity.getType(), blockEntity.getBlockPos(), BlockEntityType.getKey(blockEntity.getType()), e);
                        buffers.discard();
                        return null;
                    }
                }
            }
        }
        return new EntityMeshes(new Vec3(camera.x(), camera.y(), camera.z()), buffers.build());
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
