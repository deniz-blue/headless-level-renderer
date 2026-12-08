package lt.tsx.headlessmc.render;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

record DetachedColumn(@Nullable LevelChunk chunk, SectionLight light, List<Entity> entities) {
    static final DetachedColumn NEVER_GENERATED = new DetachedColumn(null, (layer, section) -> null, List.of());
}
