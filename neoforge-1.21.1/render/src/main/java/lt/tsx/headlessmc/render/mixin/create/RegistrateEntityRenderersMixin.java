package lt.tsx.headlessmc.render.mixin.create;

import com.tterrag.registrate.builders.AbstractBuilder;
import com.tterrag.registrate.builders.EntityBuilder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityBuilder.class)
abstract class RegistrateEntityRenderersMixin {
    @Redirect(method = "renderer", at = @At(value = "FIELD", target = "Lnet/neoforged/fml/loading/FMLEnvironment;dist:Lnet/neoforged/api/distmarker/Dist;"))
    private Dist headlessmc$clientForCreate() {
        return ((AbstractBuilder<?, ?, ?, ?>) (Object) this).getOwner().getModid().equals("create") ? Dist.CLIENT : FMLEnvironment.dist;
    }
}
