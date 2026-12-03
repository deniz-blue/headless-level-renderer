package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.LevelViewDrawing;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl", remap = false)
abstract class FlywheelVisualizationMixin {
    @Inject(method = "supportsVisualization", at = @At("HEAD"), cancellable = true)
    private static void headlessmc$leaveDrawingToVanillaRenderers(LevelAccessor level, CallbackInfoReturnable<Boolean> supported) {
        if (LevelViewDrawing.isRunningOnThisThread()) supported.setReturnValue(false);
    }
}
