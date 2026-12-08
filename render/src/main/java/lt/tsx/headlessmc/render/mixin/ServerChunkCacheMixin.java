package lt.tsx.headlessmc.render.mixin;

import lt.tsx.headlessmc.render.LevelViews;
import lt.tsx.headlessmc.render.ServerViewColumns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), cancellable = true)
    private void answerViewsWithoutLoading(int chunkX, int chunkZ, ChunkStatus status, boolean required, CallbackInfoReturnable<ChunkAccess> callback) {
        ServerViewColumns reading = ServerViewColumns.reading();
        if (reading != null) callback.setReturnValue(reading.chunkWithoutLoading(((ServerChunkCache) (Object) this).level, chunkX, chunkZ, required));
    }

    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void markViewSectionsAroundBlock(BlockPos pos, CallbackInfo callback) {
        LevelViews.blockChanged(((ServerChunkCache) (Object) this).level, pos);
    }

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void markViewSectionLight(LightLayer layer, SectionPos section, CallbackInfo callback) {
        LevelViews.sectionChanged(((ServerChunkCache) (Object) this).level, section.x(), section.y(), section.z());
    }
}
