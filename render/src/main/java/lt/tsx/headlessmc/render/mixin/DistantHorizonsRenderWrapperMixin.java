package lt.tsx.headlessmc.render.mixin;

import com.seibel.distanthorizons.core.util.math.Vec3d;
import com.seibel.distanthorizons.core.util.math.Vec3f;
import java.awt.Color;
import lt.tsx.headlessmc.render.DistantHorizonsTerrain;
import lt.tsx.headlessmc.render.FarTerrainView;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.minecraft.MinecraftRenderWrapper_neoforge", remap = false)
abstract class DistantHorizonsRenderWrapperMixin {
    @Inject(method = "getCameraExactPosition", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewPosition(CallbackInfoReturnable<Vec3d> position) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) position.setReturnValue(new Vec3d(view.camera().x(), view.camera().y(), view.camera().z()));
    }

    @Inject(method = "getLookAtVector", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewDirection(CallbackInfoReturnable<Vec3f> direction) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view == null) return;
        Vec3 look = Vec3.directionFromRotation(view.camera().pitch(), view.camera().yaw());
        direction.setReturnValue(new Vec3f((float) look.x, (float) look.y, (float) look.z));
    }

    @Inject(method = "getRenderDistance", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewDistance(CallbackInfoReturnable<Integer> chunks) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) chunks.setReturnValue(view.distanceInChunks());
    }

    @Inject(method = "getTargetFramebuffer", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewFramebuffer(CallbackInfoReturnable<Integer> id) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) id.setReturnValue(view.target().frameBufferId);
    }

    @Inject(method = "getColorTextureId", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewColourTexture(CallbackInfoReturnable<Integer> id) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) id.setReturnValue(view.target().getColorTextureId());
    }

    @Inject(method = "getDepthTextureId", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewDepthTexture(CallbackInfoReturnable<Integer> id) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) id.setReturnValue(view.target().getDepthTextureId());
    }

    @Inject(method = "getTargetFramebufferViewportWidth", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewWidth(CallbackInfoReturnable<Integer> pixels) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) pixels.setReturnValue(view.target().viewWidth);
    }

    @Inject(method = "getTargetFramebufferViewportHeight", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewHeight(CallbackInfoReturnable<Integer> pixels) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) pixels.setReturnValue(view.target().viewHeight);
    }

    @Inject(method = "getFogColor", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewFogColour(float partialTick, CallbackInfoReturnable<Color> colour) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) colour.setReturnValue(headlessmc$colour(view.sky().fogColour()));
    }

    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
    private void headlessmc$viewSkyColour(CallbackInfoReturnable<Color> colour) {
        FarTerrainView view = DistantHorizonsTerrain.viewDrawnOnThisThread();
        if (view != null) colour.setReturnValue(headlessmc$colour(view.sky().skyColour()));
    }

    private static Color headlessmc$colour(Vec3 colour) {
        return new Color((float) Math.clamp(colour.x, 0.0, 1.0), (float) Math.clamp(colour.y, 0.0, 1.0), (float) Math.clamp(colour.z, 0.0, 1.0));
    }
}
