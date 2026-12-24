package lt.tsx.hlr.render.mixin.create;

import java.util.Map;
import java.util.concurrent.Callable;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.SuperByteBufferCache;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SuperByteBufferCache.class)
abstract class SuperByteBufferCacheMixin {
    @Shadow
    @Final
    protected Map<SuperByteBufferCache.Compartment<?>, ?> caches;

    @Shadow
    public abstract void registerCompartment(SuperByteBufferCache.Compartment<?> compartment);

    @Inject(method = "get", at = @At("HEAD"))
    private <T> void hlr$registerCompartmentsOfClientSetup(
        SuperByteBufferCache.Compartment<T> compartment, T key, Callable<SuperByteBuffer> supplier, CallbackInfoReturnable<SuperByteBuffer> callback
    ) {
        if (!caches.containsKey(compartment)) registerCompartment(compartment);
    }
}
