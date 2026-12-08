package lt.tsx.headlessmc.render.mixin.create;

import com.tterrag.registrate.builders.AbstractBuilder;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.builders.BlockEntityBuilder;
import com.tterrag.registrate.builders.EntityBuilder;
import com.tterrag.registrate.builders.ItemBuilder;
import com.tterrag.registrate.util.RegistrateDistExecutor;
import java.util.function.Supplier;
import net.neoforged.api.distmarker.Dist;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin({BlockBuilder.class, BlockEntityBuilder.class, EntityBuilder.class, ItemBuilder.class})
abstract class RegistrateClientRegistrationsMixin {
    @Redirect(
        method = "*",
        at = @At(value = "INVOKE", target = "Lcom/tterrag/registrate/util/RegistrateDistExecutor;unsafeRunWhenOn(Lnet/neoforged/api/distmarker/Dist;Ljava/util/function/Supplier;)V")
    )
    private void headlessmc$runClientRegistrationsForCreate(Dist dist, Supplier<Runnable> registration) {
        if (dist == Dist.CLIENT && ((AbstractBuilder<?, ?, ?, ?>) (Object) this).getOwner().getModid().equals("create")) registration.get().run();
        else RegistrateDistExecutor.unsafeRunWhenOn(dist, registration);
    }
}
