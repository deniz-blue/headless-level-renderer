package lt.tsx.hlr.render.mixin;

import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConduitBlockEntity.class)
public interface ConduitRotationAccessor {
    @Accessor("activeRotation")
    float hlr$activeRotation();

    @Accessor("activeRotation")
    void hlr$setActiveRotation(float rotation);
}
