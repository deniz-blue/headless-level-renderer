package lt.tsx.headlessmc.render;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

record ClientViewColumns(Level level) implements ViewColumns {
    @Override
    public boolean copy(SectionCopies copies, ChunkPos column) {
        LevelChunk chunk = chunk(column.x, column.z);
        if (chunk == null) return false;
        copies.copyColumn(SectionLight.of(level.getLightEngine()), chunk);
        return true;
    }

    @Override
    public @Nullable LevelChunk chunk(int chunkX, int chunkZ) {
        return level.getChunkSource().getChunkNow(chunkX, chunkZ);
    }
}
