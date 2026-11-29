package lt.tsx.headlessmc.render.mixin.create;

import lt.tsx.headlessmc.render.create.CreateClientOnServer;
import net.neoforged.neoforge.client.loading.ClientModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// ItemBlockRenderTypes.setRenderLayer refuses to run unless ClientModLoader is loading.
@Mixin(ClientModLoader.class)
abstract class ClientModLoaderMixin {
    @Inject(method = "isLoading", at = @At("HEAD"), cancellable = true)
    private static void headlessmc$loadingDuringCreateClientSetup(CallbackInfoReturnable<Boolean> loading) {
        if (CreateClientOnServer.isSettingUp()) loading.setReturnValue(true);
    }
}
