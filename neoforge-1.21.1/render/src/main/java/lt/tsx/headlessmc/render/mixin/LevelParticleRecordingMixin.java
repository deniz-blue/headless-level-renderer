package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.ServerViewParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
abstract class LevelParticleRecordingMixin {
    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V", at = @At("HEAD"))
    private void recordParticle(ParticleOptions options, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfo callback) {
        ServerViewParticles.recordIfActive(options, x, y, z, xSpeed, ySpeed, zSpeed);
    }

    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V", at = @At("HEAD"))
    private void recordForcedParticle(ParticleOptions options, boolean force, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfo callback) {
        ServerViewParticles.recordIfActive(options, x, y, z, xSpeed, ySpeed, zSpeed);
    }

    @Inject(method = "addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V", at = @At("HEAD"))
    private void recordAlwaysVisibleParticle(ParticleOptions options, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfo callback) {
        ServerViewParticles.recordIfActive(options, x, y, z, xSpeed, ySpeed, zSpeed);
    }

    @Inject(method = "addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V", at = @At("HEAD"))
    private void recordAlwaysVisibleParticleIgnoringRange(ParticleOptions options, boolean ignoreRange, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed, CallbackInfo callback) {
        ServerViewParticles.recordIfActive(options, x, y, z, xSpeed, ySpeed, zSpeed);
    }
}
