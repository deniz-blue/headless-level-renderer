package lt.tsx.hlr.render.mixin;

import java.util.function.Function;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A multipart model is baked once per block state. FerriteCore shares those bakes only on a client, where its mixins for it apply.
@Mixin(MultiPart.class)
abstract class MultiPartMixin {
    @Unique
    private @Nullable ModelState hlr$bakedWith;
    @Unique
    private @Nullable BakedModel hlr$bakedModel;

    @Inject(method = "bake", at = @At("HEAD"), cancellable = true)
    private void hlr$reuseBakedModel(
        ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, CallbackInfoReturnable<BakedModel> callback
    ) {
        if (state == hlr$bakedWith) callback.setReturnValue(hlr$bakedModel);
    }

    @Inject(method = "bake", at = @At("RETURN"))
    private void hlr$keepBakedModel(
        ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, CallbackInfoReturnable<BakedModel> callback
    ) {
        hlr$bakedWith = state;
        hlr$bakedModel = callback.getReturnValue();
    }
}
