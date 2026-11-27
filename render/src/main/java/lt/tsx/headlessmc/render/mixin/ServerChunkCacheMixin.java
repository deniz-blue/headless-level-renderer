package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void markViewSectionsAroundBlock(BlockPos pos, CallbackInfo callback) {
        LevelViews.blockChanged(((ServerChunkCache) (Object) this).level, pos);
    }

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void markViewSectionLight(LightLayer layer, SectionPos section, CallbackInfo callback) {
        LevelViews.sectionChanged(((ServerChunkCache) (Object) this).level, section.x(), section.y(), section.z());
    }
}
