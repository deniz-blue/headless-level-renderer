package lt.tsx.hlr.render;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import lt.tsx.hlr.api.CameraPose;
import lt.tsx.hlr.api.LevelViewOptions;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

record ExtractedEntities(List<EntityRenderState> entities, List<BlockEntityRenderState> blockEntities) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<EntityType<?>> FAILED_ENTITY_TYPES = ConcurrentHashMap.newKeySet();
    private static final Set<BlockEntityType<?>> FAILED_BLOCK_ENTITY_TYPES = ConcurrentHashMap.newKeySet();
    private static final double BLOCK_ENTITY_REACH = 2.0;

    static ExtractedEntities none() {
        return new ExtractedEntities(List.of(), List.of());
    }

    static ExtractedEntities extract(
        ServerViewColumns columns, Executor renderThread, CameraPose camera, int width, int height, LevelViewOptions options, float partialTick
    ) {
        Vec3 eye = MinecraftPoses.positionOf(camera);
        Frustum frustum = CameraProjection.frustum(camera, options, width, height);
        ChunkPos centre = ChunkPos.containing(BlockPos.containing(eye));
        int distance = options.distanceInChunks();
        return new ExtractedEntities(
            extractEntities(columns, renderThread, camera, eye, frustum, centre, distance, partialTick),
            extractBlockEntities(columns, eye, frustum, centre, distance, partialTick)
        );
    }

    private static List<EntityRenderState> extractEntities(
        ServerViewColumns columns, Executor renderThread, CameraPose camera, Vec3 eye, Frustum frustum, ChunkPos centre, int distance, float partialTick
    ) {
        EntityRenderDispatcher renderers = Minecraft.getInstance().getEntityRenderDispatcher();
        renderers.prepare(posedCamera(camera), null);
        AABB area = new AABB(
            (centre.x() - distance) * 16, columns.level().getMinY(), (centre.z() - distance) * 16,
            (centre.x() + distance + 1) * 16, columns.level().getMaxY() + 1, (centre.z() + distance + 1) * 16
        );
        List<EntityRenderState> states = new ArrayList<>();
        for (Entity found : columns.entities(area)) {
            Entity entity = found instanceof ServerPlayer player ? ServerViewPlayer.copyOf(player) : found;
            if (FAILED_ENTITY_TYPES.contains(entity.getType()) || entity.getBoundingBox().contains(eye)) continue;
            try {
                if (renderers.getRenderer(entity) == null) continue;
                if (!renderers.shouldRender(entity, frustum, eye.x, eye.y, eye.z, partialTick)) continue;
                // Minecraft splits a text display's lines while extracting it, uploading any glyph it hasn't used yet to the GPU.
                states.add(entity instanceof Display.TextDisplay
                    ? CompletableFuture.supplyAsync(() -> renderers.extractEntity(entity, partialTick), renderThread).join()
                    : renderers.extractEntity(entity, partialTick));
            } catch (RuntimeException e) {
                FAILED_ENTITY_TYPES.add(entity.getType());
                LOGGER.error("Drawing {} failed; level views skip {} from now on", entity, EntityType.getKey(entity.getType()), e);
            }
        }
        return states;
    }

    private static List<BlockEntityRenderState> extractBlockEntities(
        ServerViewColumns columns, Vec3 eye, Frustum frustum, ChunkPos centre, int distance, float partialTick
    ) {
        BlockEntityRenderDispatcher renderers = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        renderers.prepare(eye);
        List<BlockEntityRenderState> states = new ArrayList<>();
        for (int chunkX = centre.x() - distance; chunkX <= centre.x() + distance; chunkX++) {
            for (int chunkZ = centre.z() - distance; chunkZ <= centre.z() + distance; chunkZ++) {
                LevelChunk chunk = columns.chunk(chunkX, chunkZ);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (FAILED_BLOCK_ENTITY_TYPES.contains(blockEntity.getType())) continue;
                    try {
                        BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = renderers.getRenderer(blockEntity);
                        if (renderer == null) continue;
                        boolean offScreen = renderer.shouldRenderOffScreen();
                        if (!offScreen && !frustum.isVisible(new AABB(blockEntity.getBlockPos()).inflate(BLOCK_ENTITY_REACH))) continue;
                        BlockEntityRenderState state = renderers.tryExtractRenderState(blockEntity, partialTick, null, offScreen);
                        if (state != null) states.add(state);
                    } catch (RuntimeException e) {
                        FAILED_BLOCK_ENTITY_TYPES.add(blockEntity.getType());
                        String type = blockEntity.typeHolder().getRegisteredName();
                        LOGGER.error("Drawing {} at {} failed; level views skip {} from now on", type, blockEntity.getBlockPos(), type, e);
                    }
                }
            }
        }
        return states;
    }

    private static Camera posedCamera(CameraPose pose) {
        Camera camera = new Camera();
        camera.setPosition(MinecraftPoses.positionOf(pose));
        camera.setRotation(pose.yaw(), pose.pitch());
        return camera;
    }
}
