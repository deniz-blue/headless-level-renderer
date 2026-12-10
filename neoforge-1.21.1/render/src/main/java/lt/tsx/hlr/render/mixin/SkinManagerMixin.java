package lt.tsx.hlr.render.mixin;

import java.time.Duration;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(SkinManager.class)
abstract class SkinManagerMixin {
    // The game forgets a skin 15 seconds after the last frame that used it, and a server may draw one picture an hour.
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/google/common/cache/CacheBuilder;expireAfterAccess(Ljava/time/Duration;)Lcom/google/common/cache/CacheBuilder;", remap = false))
    private Duration hlr$keepSkinsBetweenPictures(Duration gameDuration) {
        return Duration.ofHours(1);
    }
}
