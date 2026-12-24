package lt.tsx.hlr.render.mixin;

import lt.tsx.hlr.render.QuadVertexSharing;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// FerriteCore shares these arrays only on a client, where its mixin for it applies.
@Mixin(SimpleBakedModel.Builder.class)
abstract class SimpleBakedModelBuilderMixin {
    @Inject(method = "addCulledFace", at = @At("HEAD"))
    private void hlr$shareCulledFace(Direction facing, BakedQuad quad, CallbackInfoReturnable<SimpleBakedModel.Builder> callback) {
        hlr$shareVertices(quad);
    }

    @Inject(method = "addUnculledFace", at = @At("HEAD"))
    private void hlr$shareUnculledFace(BakedQuad quad, CallbackInfoReturnable<SimpleBakedModel.Builder> callback) {
        hlr$shareVertices(quad);
    }

    @Unique
    private static void hlr$shareVertices(BakedQuad quad) {
        int[] shared = QuadVertexSharing.equalArraySeenBefore(quad.getVertices());
        if (shared != quad.getVertices()) ((BakedQuadAccessor) quad).hlr$setVertices(shared);
    }
}
