package lt.tsx.headlessmc.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;

import java.util.function.Predicate;

interface ViewParticles {
    ViewParticles CLIENT = (lightmap, camera, frustum, types) -> {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.particleEngine.render(lightmap, camera, minecraft.getTimer().getGameTimeDeltaPartialTick(true), frustum, types);
    };

    void draw(LightTexture lightmap, PosedMinecraftCamera camera, Frustum frustum, Predicate<ParticleRenderType> types);
}
