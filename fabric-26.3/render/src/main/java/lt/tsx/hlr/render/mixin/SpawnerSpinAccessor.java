package lt.tsx.hlr.render.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BaseSpawner.class)
public interface SpawnerSpinAccessor {
    @Accessor("spin")
    void hlr$setSpin(double spin);

    @Accessor("oSpin")
    void hlr$setPreviousSpin(double spin);

    @Accessor("spawnDelay")
    int hlr$spawnDelay();

    @Invoker("isNearPlayer")
    boolean hlr$isNearPlayer(Level level, BlockPos pos);
}
