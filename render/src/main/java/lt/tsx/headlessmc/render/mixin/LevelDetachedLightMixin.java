package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.ServerViewColumns;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Level.class)
abstract class LevelDetachedLightMixin implements BlockAndTintGetter {
    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        BlockAndTintGetter detached = detachedLightAt(pos);
        return detached != null ? detached.getBrightness(layer, pos) : BlockAndTintGetter.super.getBrightness(layer, pos);
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        BlockAndTintGetter detached = detachedLightAt(pos);
        return detached != null ? detached.getRawBrightness(pos, darkening) : BlockAndTintGetter.super.getRawBrightness(pos, darkening);
    }

    @Unique
    private @Nullable BlockAndTintGetter detachedLightAt(BlockPos pos) {
        ServerViewColumns reading = ServerViewColumns.reading();
        return reading == null ? null : reading.detachedLightAt((Level) (Object) this, pos);
    }
}
