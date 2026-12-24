package lt.tsx.hlr.render.mixin.create;

import com.mojang.logging.LogUtils;
import com.tterrag.registrate.builders.AbstractBuilder;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.builders.BlockEntityBuilder;
import com.tterrag.registrate.builders.EntityBuilder;
import com.tterrag.registrate.builders.ItemBuilder;
import com.tterrag.registrate.util.RegistrateDistExecutor;
import java.util.function.Supplier;
import lt.tsx.hlr.render.create.CreateClientOnServer;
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
    private void hlr$runClientRegistrationsForCreateAndAddons(Dist dist, Supplier<Runnable> registration) {
        AbstractBuilder<?, ?, ?, ?> builder = (AbstractBuilder<?, ?, ?, ?>) (Object) this;
        if (dist != Dist.CLIENT || !CreateClientOnServer.adoptsClientRegistrationsOf(builder.getOwner())) {
            RegistrateDistExecutor.unsafeRunWhenOn(dist, registration);
            return;
        }
        try {
            registration.get().run();
        } catch (RuntimeException | LinkageError e) {
            LogUtils.getLogger().error("A client registration of {} failed; level views may draw it wrong", builder.getName(), e);
        }
    }
}
