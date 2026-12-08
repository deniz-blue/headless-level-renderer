package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelViewOptions;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;

record LevelEnvironment(LightmapRenderState lightmap, SkyRenderState sky, FogData fog, CardinalLighting.Type cardinalLighting, long gameTime) {
    private static final float PARTIAL_TICK = 1.0F;
    private static final Vector3fc LAVA_FOG_COLOUR = new Vector3f(0.6F, 0.1F, 0.0F);
    private static final Vector3fc POWDER_SNOW_FOG_COLOUR = new Vector3f(0.623F, 0.734F, 0.785F);

    private enum Medium {
        AIR, WATER, LAVA, POWDER_SNOW
    }

    static LevelEnvironment of(ServerLevel level, CameraPose camera, LevelViewOptions options) {
        Vec3 eye = MinecraftPoses.positionOf(camera);
        EnvironmentAttributeProbe attributes = new EnvironmentAttributeProbe();
        attributes.tick(level, eye);
        Medium medium = mediumAt(level, eye);
        return new LevelEnvironment(
            lightmap(attributes, options.brightness()),
            sky(level, attributes, eye, medium),
            fog(level, attributes, camera, options, medium),
            level.dimensionType().cardinalLightType(),
            level.getGameTime()
        );
    }

    private static Medium mediumAt(ServerLevel level, Vec3 eye) {
        BlockPos pos = BlockPos.containing(eye);
        if (!level.hasChunkAt(pos)) return Medium.AIR;
        FluidState fluid = level.getFluidState(pos);
        if (!fluid.isEmpty() && eye.y < pos.getY() + fluid.getHeight(level, pos)) {
            return fluid.is(FluidTags.LAVA) ? Medium.LAVA : Medium.WATER;
        }
        return level.getBlockState(pos).is(Blocks.POWDER_SNOW) ? Medium.POWDER_SNOW : Medium.AIR;
    }

    private static LightmapRenderState lightmap(EnvironmentAttributeProbe attributes, float brightness) {
        LightmapRenderState state = new LightmapRenderState();
        state.needsUpdate = true;
        state.blockFactor = 1.4F;
        state.blockLightTint = attributes.getValue(EnvironmentAttributes.BLOCK_LIGHT_TINT, PARTIAL_TICK);
        state.skyFactor = attributes.getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, PARTIAL_TICK);
        state.skyLightColor = attributes.getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, PARTIAL_TICK);
        state.ambientColor = attributes.getValue(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, PARTIAL_TICK);
        state.nightVisionColor = attributes.getValue(EnvironmentAttributes.NIGHT_VISION_COLOR, PARTIAL_TICK);
        state.brightness = brightness;
        return state;
    }

    // SkyRenderer.extractRenderState, which takes a ClientLevel, without the End flash.
    private static SkyRenderState sky(ServerLevel level, EnvironmentAttributeProbe attributes, Vec3 eye, Medium medium) {
        SkyRenderState state = new SkyRenderState();
        if (medium == Medium.LAVA || medium == Medium.POWDER_SNOW) return state;
        state.skybox = level.dimensionType().skybox();
        if (state.skybox != DimensionType.Skybox.OVERWORLD) return state;
        float radians = (float) (Math.PI / 180.0);
        state.sunAngle = attributes.getValue(EnvironmentAttributes.SUN_ANGLE, PARTIAL_TICK) * radians;
        state.moonAngle = attributes.getValue(EnvironmentAttributes.MOON_ANGLE, PARTIAL_TICK) * radians;
        state.starAngle = attributes.getValue(EnvironmentAttributes.STAR_ANGLE, PARTIAL_TICK) * radians;
        state.rainBrightness = 1.0F - level.getRainLevel(PARTIAL_TICK);
        state.starBrightness = attributes.getValue(EnvironmentAttributes.STAR_BRIGHTNESS, PARTIAL_TICK);
        state.sunriseAndSunsetColor = attributes.getValue(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, PARTIAL_TICK);
        state.moonPhase = attributes.getValue(EnvironmentAttributes.MOON_PHASE, PARTIAL_TICK);
        state.skyColor = attributes.getValue(EnvironmentAttributes.SKY_COLOR, PARTIAL_TICK);
        double horizon = level.isFlat() ? level.getMinY() : 63.0;
        state.shouldRenderDarkDisc = eye.y < horizon;
        return state;
    }

    // FogRenderer.setupFog and its fog environments, which take a ClientLevel, without mob effects and boss fog.
    private static FogData fog(ServerLevel level, EnvironmentAttributeProbe attributes, CameraPose camera, LevelViewOptions options, Medium medium) {
        float distance = options.distanceInBlocks();
        FogData fog = new FogData();
        fog.color.set(fogColour(level, attributes, camera, options.distanceInChunks(), medium));
        switch (medium) {
            case AIR -> airFogRange(level, attributes, camera, distance, fog);
            case WATER -> {
                fog.environmentalStart = attributes.getValue(EnvironmentAttributes.WATER_FOG_START_DISTANCE, PARTIAL_TICK);
                fog.environmentalEnd = attributes.getValue(EnvironmentAttributes.WATER_FOG_END_DISTANCE, PARTIAL_TICK);
                fog.skyEnd = fog.environmentalEnd;
                fog.cloudEnd = fog.environmentalEnd;
            }
            case LAVA -> enclosingFogRange(0.25F, 1.0F, fog);
            case POWDER_SNOW -> enclosingFogRange(0.0F, 2.0F, fog);
        }
        fog.renderDistanceStart = distance - Mth.clamp(distance / 10.0F, 4.0F, 64.0F);
        fog.renderDistanceEnd = distance;
        return fog;
    }

    private static void enclosingFogRange(float start, float end, FogData fog) {
        fog.environmentalStart = start;
        fog.environmentalEnd = end;
        fog.skyEnd = end;
        fog.cloudEnd = end;
    }

    private static void airFogRange(ServerLevel level, EnvironmentAttributeProbe attributes, CameraPose camera, float distance, FogData fog) {
        BlockPos pos = BlockPos.containing(camera.x(), camera.y(), camera.z());
        float rain = level.getRainLevel(PARTIAL_TICK);
        float rainFog = 0.0F;
        if (rain > 0.0F && level.hasChunkAt(pos)) {
            float skyLight = Mth.clamp((level.getBrightness(LightLayer.SKY, pos) - 8.0F) / 7.0F, 0.0F, 1.0F);
            rainFog = rain * skyLight * (level.getBiome(pos).value().hasPrecipitation() ? 1.0F : 0.5F);
        }
        fog.environmentalStart = attributes.getValue(EnvironmentAttributes.FOG_START_DISTANCE, PARTIAL_TICK) - 160.0F * rainFog;
        float end = attributes.getValue(EnvironmentAttributes.FOG_END_DISTANCE, PARTIAL_TICK);
        fog.environmentalEnd = Math.max(Math.min(96.0F, end), end - 256.0F * rainFog);
        fog.skyEnd = Math.min(distance, attributes.getValue(EnvironmentAttributes.SKY_FOG_END_DISTANCE, PARTIAL_TICK));
        fog.cloudEnd = attributes.getValue(EnvironmentAttributes.CLOUD_FOG_END_DISTANCE, PARTIAL_TICK);
    }

    private static Vector4f fogColour(
        ServerLevel level, EnvironmentAttributeProbe attributes, CameraPose camera, int distanceInChunks, Medium medium
    ) {
        Vector3fc colour = switch (medium) {
            case AIR -> airFogColour(level, attributes, camera, distanceInChunks);
            case WATER -> attributes.getValue(EnvironmentAttributes.WATER_FOG_COLOR, PARTIAL_TICK);
            case LAVA -> LAVA_FOG_COLOUR;
            case POWDER_SNOW -> POWDER_SNOW_FOG_COLOUR;
        };
        float onset = level.dimensionType().skybox() == DimensionType.Skybox.OVERWORLD && !level.isFlat() ? 32.0F : 1.0F;
        float darkness = Mth.clamp((onset + level.getMinY() - (float) camera.y()) / onset, 0.0F, 1.0F);
        if (darkness > 0.0F && (medium == Medium.AIR || medium == Medium.WATER)) colour = ARGB.scaleRGB(colour, Mth.square(1.0F - darkness));
        return new Vector4f(colour.x(), colour.y(), colour.z(), 1.0F);
    }

    private static Vector3fc airFogColour(ServerLevel level, EnvironmentAttributeProbe attributes, CameraPose camera, int distanceInChunks) {
        Vector3fc colour = attributes.getValue(EnvironmentAttributes.FOG_COLOR, PARTIAL_TICK);
        if (distanceInChunks >= 4) {
            float sunAngle = attributes.getValue(EnvironmentAttributes.SUN_ANGLE, PARTIAL_TICK) * (float) (Math.PI / 180.0);
            float sunX = Mth.sin(sunAngle) > 0.0F ? -1.0F : 1.0F;
            float facingSun = (float) Vec3.directionFromRotation(camera.pitch(), camera.yaw()).x * sunX;
            Vector4fc sunrise = attributes.getValue(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, PARTIAL_TICK);
            if (facingSun > 0.0F && sunrise.w() > 0.0F) {
                colour = ARGB.srgbLerp(facingSun * sunrise.w(), colour, new Vector3f(sunrise.x(), sunrise.y(), sunrise.z()));
            }
        }
        Vector3fc sky = attributes.getValue(EnvironmentAttributes.SKY_COLOR, PARTIAL_TICK);
        float rain = level.getRainLevel(PARTIAL_TICK);
        if (rain > 0.0F) sky = ARGB.scaleRGB(sky, 1.0F - rain * 0.5F, 1.0F - rain * 0.5F, 1.0F - rain * 0.4F);
        float thunder = level.getThunderLevel(PARTIAL_TICK);
        if (thunder > 0.0F) sky = ARGB.scaleRGB(sky, 1.0F - thunder * 0.5F);
        float skyFogEnd = Math.min(attributes.getValue(EnvironmentAttributes.SKY_FOG_END_DISTANCE, PARTIAL_TICK) / 16.0F, distanceInChunks);
        float skyShare = 1.0F - (float) Math.pow(Mth.clampedLerp(skyFogEnd / 32.0F, 0.25F, 1.0F), 0.25);
        return ARGB.srgbLerp(skyShare, colour, sky);
    }
}
