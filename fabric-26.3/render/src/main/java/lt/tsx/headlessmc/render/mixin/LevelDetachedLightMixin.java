package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.ServerViewColumns;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelDetachedLightMixin implements BlockAndLightGetter {
    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        BlockAndLightGetter detached = detachedLightAt(pos);
        return detached != null ? detached.getBrightness(layer, pos) : BlockAndLightGetter.super.getBrightness(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        BlockAndLightGetter detached = detachedLightAt(pos);
        return detached != null ? detached.getRawBrightness(pos, darkening) : BlockAndLightGetter.super.getRawBrightness(pos, darkening);
    }

    @Unique
    private @Nullable BlockAndLightGetter detachedLightAt(BlockPos pos) {
        ServerViewColumns reading = ServerViewColumns.reading();
        return reading == null ? null : reading.detachedLightAt((Level) (Object) this, pos);
    }
}
