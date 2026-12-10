package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.axolotl.Axolotl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Axolotl.class)
public interface AxolotlAnimationsInvoker {
    @Invoker("tickBabyAnimations")
    void hlr$tickBabyAnimations();

    @Invoker("tickAdultAnimations")
    void hlr$tickAdultAnimations();
}
