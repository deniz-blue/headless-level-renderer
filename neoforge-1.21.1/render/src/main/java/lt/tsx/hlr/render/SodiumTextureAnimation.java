package lt.tsx.hlr.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import lt.tsx.hlr.render.mixin.TextureAtlasAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

final class SodiumTextureAnimation {
    private static final @Nullable MethodHandle MARK_SPRITE_ACTIVE =
        FMLEnvironment.dist.isClient() && ModList.get().isLoaded("sodium") ? findMarkSpriteActive() : null;

    // Sodium uploads the next frame of an animated sprite only if it was marked active since the last tick, and Sodium
    // marks only what the game window draws.
    static void markBlockSpritesActive() {
        if (MARK_SPRITE_ACTIVE == null) return;
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        for (TextureAtlasSprite sprite : ((TextureAtlasAccessor) atlas).hlr$spritesByName().values()) {
            try {
                MARK_SPRITE_ACTIVE.invokeExact(sprite);
            } catch (Throwable failure) {
                throw new IllegalStateException("Sodium could not mark " + sprite.contents().name() + " active", failure);
            }
        }
    }

    private static MethodHandle findMarkSpriteActive() {
        try {
            Class<?> spriteUtil = Class.forName("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
            return MethodHandles.publicLookup()
                .findVirtual(spriteUtil, "markSpriteActive", MethodType.methodType(void.class, TextureAtlasSprite.class))
                .bindTo(spriteUtil.getField("INSTANCE").get(null));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("this Sodium has no SpriteUtil API", exception);
        }
    }
}
