package lt.tsx.headlessmc.render.mixin;

import com.seibel.distanthorizons.api.interfaces.override.IDhApiOverrideable;
import com.seibel.distanthorizons.coreapi.interfaces.dependencyInjection.IOverrideInjector;
import lt.tsx.headlessmc.render.LevelViewDrawing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.coreapi.DependencyInjection.OverrideInjector", remap = false)
abstract class DistantHorizonsOverridesMixin {
    @Shadow
    public abstract <T extends IDhApiOverrideable> T get(Class<T> type, int priority);

    @Inject(method = "get(Ljava/lang/Class;)Lcom/seibel/distanthorizons/api/interfaces/override/IDhApiOverrideable;", at = @At("HEAD"), cancellable = true)
    private <T extends IDhApiOverrideable> void headlessmc$noOverridesFromOtherModsForLevelViews(Class<T> type, CallbackInfoReturnable<T> found) {
        if (LevelViewDrawing.isRunningOnThisThread()) found.setReturnValue(get(type, IOverrideInjector.CORE_PRIORITY));
    }
}
