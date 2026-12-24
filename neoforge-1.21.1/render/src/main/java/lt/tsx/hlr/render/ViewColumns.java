package lt.tsx.hlr.render;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

interface ViewColumns {
    static ViewColumns of(Level level) {
        return level instanceof ServerLevel server ? new ServerViewColumns(server) : new ClientViewColumns(level);
    }

    Level level();

    boolean copy(SectionCopies copies, ChunkPos column);

    @Nullable LevelChunk chunk(int chunkX, int chunkZ);

    default @Nullable LevelChunk chunkInMemory(int chunkX, int chunkZ) {
        return chunk(chunkX, chunkZ);
    }

    default List<Entity> entities(AABB area) {
        return level().getEntities((Entity) null, area, entity -> true);
    }

    default boolean isOutdated(long column) {
        return false;
    }

    default void forgetColumnsExcept(Predicate<Long> needed) {
    }

    default void readLevel(Runnable reading) {
        reading.run();
    }

    default <T> T readFromAnotherThread(Supplier<T> reading) {
        return reading.get();
    }

    default void keepAsCopied(LevelChunk chunk) {
    }
}
