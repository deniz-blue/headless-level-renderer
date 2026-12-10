package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(CopperGolem.class)
public interface CopperGolemAnimationsInvoker {
    @Invoker("setupAnimationStates")
    void hlr$setupAnimationStates();
}
