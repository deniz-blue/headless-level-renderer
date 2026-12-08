package lt.tsx.headlessmc.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
interface FarTerrain {
    void drawBeforeChunkLayer(RenderType layer, FarTerrainView view);

    static @Nullable FarTerrain of(Level level) {
        if (level.isClientSide() && ModList.get().isLoaded("distanthorizons")) return DistantHorizonsTerrain.of((ClientLevel) level);
        return null;
    }
}
