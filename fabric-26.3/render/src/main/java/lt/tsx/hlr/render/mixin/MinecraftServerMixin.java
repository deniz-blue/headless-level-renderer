package lt.tsx.hlr.render.mixin;

import lt.tsx.hlr.render.LevelViews;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    // An empty server pauses itself, and tickServer then returns before Fabric API's tick events.
    @Inject(method = "processPacketsAndTick", at = @At("TAIL"))
    private void tickViewsWhetherOrNotPaused(boolean sprinting, CallbackInfo callback) {
        LevelViews.tickServerViews();
    }
}
