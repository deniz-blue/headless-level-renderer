package lt.tsx.headlessmc.render.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.client.gui.MapRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MapRenderer.class)
abstract class MapRendererMixin {
    @Shadow
    @Final
    private Int2ObjectMap<MapRenderer.MapInstance> maps;

    @Shadow
    private MapRenderer.MapInstance getOrCreateMapInstance(MapId id, MapItemSavedData data) {
        throw new AssertionError();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void headlessmc$createMapTextureOnRenderThread(
        PoseStack pose, MultiBufferSource buffers, MapId id, MapItemSavedData data, boolean active, int light, CallbackInfo callback
    ) {
        if (!RenderSystem.isOnRenderThread() && !maps.containsKey(id.id())) LevelViews.runOnServerRenderThread(() -> getOrCreateMapInstance(id, data));
    }
}
