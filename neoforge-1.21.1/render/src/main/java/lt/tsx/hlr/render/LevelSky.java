package lt.tsx.hlr.render;

import lt.tsx.hlr.api.CameraPose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.CubicSampler;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// ClientLevel.getSkyColor and FogRenderer.setupColor for a camera in air, without lightning flashes, mob effects or void darkening.
public record LevelSky(
    DimensionSpecialEffects.SkyType type, Vec3 skyColour, Vec3 fogColour, boolean thickFog, float timeOfDay, float rainLevel, int moonPhase,
    float starBrightness, float @Nullable [] sunriseColour, boolean belowHorizon
) {
    public static LevelSky of(Level level, CameraPose camera, int distanceInChunks) {
        DimensionSpecialEffects effects = DimensionSpecialEffects.forType(level.dimensionType());
        BiomeManager biomes = level.getBiomeManager();
        Vec3 quartPosition = MinecraftPoses.positionOf(camera).subtract(2.0, 2.0, 2.0).scale(0.25);
        float timeOfDay = level.getTimeOfDay(1.0F);
        float daylight = Mth.clamp(Mth.cos(timeOfDay * Mth.TWO_PI) * 2.0F + 0.5F, 0.0F, 1.0F);
        Vec3 sky = CubicSampler.gaussianSampleVec3(
            quartPosition, (x, y, z) -> Vec3.fromRGB24(biomes.getNoiseBiomeAtQuart(x, y, z).value().getSkyColor())
        ).scale(daylight);
        sky = towardsGrey(sky, level.getRainLevel(1.0F), 0.6F);
        sky = towardsGrey(sky, level.getThunderLevel(1.0F), 0.2F);

        Vec3 fog = CubicSampler.gaussianSampleVec3(
            quartPosition,
            (x, y, z) -> effects.getBrightnessDependentFogColor(Vec3.fromRGB24(biomes.getNoiseBiomeAtQuart(x, y, z).value().getFogColor()), daylight)
        );
        fog = withSunrise(level, effects, camera, timeOfDay, fog);
        float skyShare = 1.0F - (float) Math.pow(0.25F + 0.75F * distanceInChunks / 32.0F, 0.25);
        fog = fog.add(sky.subtract(fog).scale(skyShare));
        float rain = level.getRainLevel(1.0F);
        fog = fog.multiply(1.0F - rain * 0.5F, 1.0F - rain * 0.5F, 1.0F - rain * 0.4F);
        fog = fog.scale(1.0F - level.getThunderLevel(1.0F) * 0.5F);
        float[] sunrise = effects.getSunriseColor(timeOfDay, 1.0F);
        return new LevelSky(
            effects.skyType(), sky, fog, effects.isFoggyAt(Mth.floor(camera.x()), Mth.floor(camera.z())), timeOfDay, rain, level.getMoonPhase(),
            starBrightness(timeOfDay), sunrise == null ? null : sunrise.clone(), camera.y() < horizonHeight(level)
        );
    }

    // ClientLevel.getStarBrightness
    private static float starBrightness(float timeOfDay) {
        float darkness = Mth.clamp(1.0F - (Mth.cos(timeOfDay * Mth.TWO_PI) * 2.0F + 0.25F), 0.0F, 1.0F);
        return darkness * darkness * 0.5F;
    }

    // ClientLevel.ClientLevelData.getHorizonHeight
    private static double horizonHeight(Level level) {
        if (level instanceof ServerLevel server) return server.isFlat() ? server.getMinBuildHeight() : 63.0;
        return ((ClientLevel) level).getLevelData().getHorizonHeight(level);
    }

    private static Vec3 towardsGrey(Vec3 colour, float amount, float greyScale) {
        if (amount <= 0.0F) return colour;
        double grey = (colour.x * 0.3 + colour.y * 0.59 + colour.z * 0.11) * greyScale;
        float kept = 1.0F - amount * 0.75F;
        return colour.scale(kept).add(grey * (1.0F - kept), grey * (1.0F - kept), grey * (1.0F - kept));
    }

    private static Vec3 withSunrise(Level level, DimensionSpecialEffects effects, CameraPose camera, float timeOfDay, Vec3 fog) {
        Vec3 sunSide = new Vec3(Mth.sin(level.getSunAngle(1.0F)) > 0.0F ? -1.0 : 1.0, 0.0, 0.0);
        float facing = (float) Math.max(0.0, Vec3.directionFromRotation(camera.pitch(), camera.yaw()).dot(sunSide));
        float[] sunrise = effects.getSunriseColor(timeOfDay, 1.0F);
        if (facing <= 0.0F || sunrise == null) return fog;
        float share = facing * sunrise[3];
        return fog.scale(1.0F - share).add(sunrise[0] * share, sunrise[1] * share, sunrise[2] * share);
    }
}
