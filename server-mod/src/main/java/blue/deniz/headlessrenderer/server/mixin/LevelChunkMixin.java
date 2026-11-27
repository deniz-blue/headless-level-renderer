package blue.deniz.headlessrenderer.server.mixin;

import blue.deniz.headlessrenderer.server.ChunkCopies;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void markChunkCopyChanged(BlockPos pos, BlockState state, boolean isMoving, CallbackInfoReturnable<BlockState> result) {
        ChunkCopies.blockChanged((LevelChunk) (Object) this, pos);
    }
}
