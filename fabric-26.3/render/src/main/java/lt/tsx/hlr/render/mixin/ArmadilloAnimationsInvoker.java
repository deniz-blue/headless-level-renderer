package lt.tsx.hlr.render.mixin;

import net.minecraft.world.entity.animal.armadillo.Armadillo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Armadillo.class)
public interface ArmadilloAnimationsInvoker {
    @Invoker("setupAnimationStates")
    void hlr$setupAnimationStates();
}
