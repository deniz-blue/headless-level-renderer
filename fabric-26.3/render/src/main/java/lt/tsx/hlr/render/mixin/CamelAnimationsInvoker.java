package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.camel.Camel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Camel.class)
public interface CamelAnimationsInvoker {
    @Invoker("setupAnimationStates")
    void hlr$setupAnimationStates();
}
