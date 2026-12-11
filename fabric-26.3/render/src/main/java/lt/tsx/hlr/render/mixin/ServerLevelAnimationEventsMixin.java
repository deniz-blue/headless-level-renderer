package lt.tsx.hlr.render.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.EvokerFangs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelAnimationEventsMixin {
    @Inject(method = "broadcastEntityEvent", at = @At("HEAD"))
    private void hlr$startAnimationOnServerEntityToo(Entity entity, byte event, CallbackInfo callback) {
        boolean startsAnimation = entity instanceof Warden && (event == 4 || event == 61 || event == 62)
            || entity instanceof Goat && (event == 58 || event == 59)
            || entity instanceof Armadillo && event == 64
            || entity instanceof EvokerFangs && event == 4
            || entity instanceof LivingEntity && event == EntityEvent.KINETIC_HIT;
        if (startsAnimation) entity.handleEntityEvent(event);
    }
}
