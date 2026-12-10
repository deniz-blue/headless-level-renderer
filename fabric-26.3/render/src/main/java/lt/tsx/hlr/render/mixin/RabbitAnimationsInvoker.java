package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.rabbit.Rabbit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Rabbit.class)
public interface RabbitAnimationsInvoker {
    @Invoker("setupAnimationStates")
    void hlr$setupAnimationStates();
}
