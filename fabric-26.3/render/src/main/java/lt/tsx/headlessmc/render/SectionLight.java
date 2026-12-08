package lt.tsx.headlessmc.render;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jspecify.annotations.Nullable;

@FunctionalInterface
interface SectionLight {
    @Nullable DataLayer data(LightLayer layer, SectionPos section);

    static SectionLight of(LevelLightEngine engine) {
        return (layer, section) -> engine.getLayerListener(layer).getDataLayerData(section);
    }
}
