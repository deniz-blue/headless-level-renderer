package lt.tsx.headlessmc.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

record EntitiesInView(List<Entity> entities, List<BlockEntity> blockEntities, float partialTick) {
    static final EntitiesInView NONE = new EntitiesInView(List.of(), List.of(), 1.0F);

    boolean isEmpty() {
        return entities.isEmpty() && blockEntities.isEmpty();
    }

    static EntitiesInView collect(Level level, ChunkPos centre, int distanceInChunks, float partialTick) {
        int minX = (centre.x - distanceInChunks) * 16;
        int minZ = (centre.z - distanceInChunks) * 16;
        int maxX = (centre.x + distanceInChunks + 1) * 16;
        int maxZ = (centre.z + distanceInChunks + 1) * 16;
        List<Entity> entities = level.getEntities((Entity) null, new AABB(minX, level.getMinBuildHeight(), minZ, maxX, level.getMaxBuildHeight(), maxZ), entity -> true);
        BlockEntityRenderDispatcher renderers = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        List<BlockEntity> blockEntities = new ArrayList<>();
        for (int x = centre.x - distanceInChunks; x <= centre.x + distanceInChunks; x++) {
            for (int z = centre.z - distanceInChunks; z <= centre.z + distanceInChunks; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (renderers.getRenderer(blockEntity) != null) blockEntities.add(blockEntity);
                }
            }
        }
        return new EntitiesInView(entities, blockEntities, partialTick);
    }
}
