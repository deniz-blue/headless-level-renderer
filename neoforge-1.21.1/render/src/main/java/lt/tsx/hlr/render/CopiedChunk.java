package lt.tsx.hlr.render;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.ticks.LevelChunkTicks;
import org.jetbrains.annotations.Nullable;

// ServerLevel.unload clears a chunk's block entities, and LevelChunk.getBlockEntity replaces a removed one with an empty new one.
final class CopiedChunk extends LevelChunk {
    CopiedChunk(ServerLevel level, LevelChunk source) {
        super(level, source.getPos(), UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, source.getSections(), null, null);
        source.getHeightmaps().forEach(heightmap -> setHeightmap(heightmap.getKey(), heightmap.getValue().getRawData()));
        getBlockEntities().putAll(source.getBlockEntities());
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos, EntityCreationType creationType) {
        return getBlockEntities().get(pos);
    }
}
