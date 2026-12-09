package lt.tsx.hlr.render.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SectionCompiler.class)
abstract class SectionCompilerMixin {
    @ModifyExpressionValue(
        method = "compile",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getRenderShape()Lnet/minecraft/world/level/block/RenderShape;")
    )
    private RenderShape hlr$skipBlocksInsideSolidBlocks(
        RenderShape original, @Local BlockState state, @Local(ordinal = 2) BlockPos pos, @Local(argsOnly = true) RenderSectionRegion region
    ) {
        if (original != RenderShape.MODEL || !state.isSolidRender()) return original;
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.values()) {
            neighbour.setWithOffset(pos, direction);
            if (!region.getBlockState(neighbour).isSolidRender()) return original;
        }
        return RenderShape.INVISIBLE;
    }
}
