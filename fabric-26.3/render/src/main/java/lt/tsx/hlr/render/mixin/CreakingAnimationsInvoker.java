package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.monster.creaking.Creaking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Creaking.class)
public interface CreakingAnimationsInvoker {
    @Invoker("setupAnimationStates")
    void hlr$setupAnimationStates();
}
