package lt.tsx.headlessmc.render.mixin.create;

import com.simibubi.create.content.kinetics.belt.BeltRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// BeltRenderer stacks item copies only within 16 blocks of the client's player, and a server view has a camera instead of a player.
@Mixin(BeltRenderer.class)
abstract class BeltRendererMixin {
    @Redirect(method = "renderItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 headlessmc$viewCamera(LocalPlayer player, float partialTick) {
        return Minecraft.getInstance().getBlockEntityRenderDispatcher().camera.getPosition();
    }
}
