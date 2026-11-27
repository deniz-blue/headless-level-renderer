package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;
import org.joml.Vector3f;

public record LevelLighting(boolean constantAmbientLight, int[] lightmapAbgr) {
    public static final int LIGHT_LEVELS = 16;
    private static final float VANILLA_DEFAULT_BRIGHTNESS = 0.5F;
    private static final Vector3f GREY = new Vector3f(0.75F);

    public static LevelLighting of(Level level) {
        DimensionType dimension = level.dimensionType();
        DimensionSpecialEffects effects = DimensionSpecialEffects.forType(dimension);
        float skyBrightness = skyBrightness(level);
        int[] lightmap = new int[LIGHT_LEVELS * LIGHT_LEVELS];
        for (int sky = 0; sky < LIGHT_LEVELS; sky++) {
            for (int block = 0; block < LIGHT_LEVELS; block++) {
                lightmap[sky * LIGHT_LEVELS + block] = lightmapAbgr(dimension, effects.forceBrightLightmap(), skyBrightness, sky, block);
            }
        }
        return new LevelLighting(effects.constantAmbientLight(), lightmap);
    }

    public float shade(Direction direction, boolean shade) {
        if (!shade) return constantAmbientLight ? 0.9F : 1.0F;
        return switch (direction) {
            case DOWN -> constantAmbientLight ? 0.9F : 0.5F;
            case UP -> constantAmbientLight ? 0.9F : 1.0F;
            case NORTH, SOUTH -> 0.8F;
            case WEST, EAST -> 0.6F;
        };
    }

    public float shade(float normalX, float normalY, float normalZ, boolean shade) {
        if (!shade) return constantAmbientLight ? 0.9F : 1.0F;
        return QuadLighter.calculateShade(normalX, normalY, normalZ, constantAmbientLight);
    }

    // ClientLevel.getSkyDarken(1.0F) and LightTexture.updateLightTexture, without the player's effects, lightning and torch flicker.
    private static float skyBrightness(Level level) {
        float daylight = 1.0F - Mth.clamp(1.0F - (Mth.cos(level.getTimeOfDay(1.0F) * (float) (Math.PI * 2)) * 2.0F + 0.2F), 0.0F, 1.0F);
        daylight *= 1.0F - level.getRainLevel(1.0F) * 5.0F / 16.0F;
        daylight *= 1.0F - level.getThunderLevel(1.0F) * 5.0F / 16.0F;
        return daylight * 0.8F + 0.2F;
    }

    private static int lightmapAbgr(DimensionType dimension, boolean forceBright, float skyBrightness, int sky, int block) {
        float skyLight = LightTexture.getBrightness(dimension, sky) * (skyBrightness * 0.95F + 0.05F);
        float blockLight = LightTexture.getBrightness(dimension, block) * 1.5F;
        Vector3f colour = new Vector3f(
            blockLight, blockLight * ((blockLight * 0.6F + 0.4F) * 0.6F + 0.4F), blockLight * (blockLight * blockLight * 0.6F + 0.4F)
        );
        if (forceBright) {
            colour.lerp(new Vector3f(0.99F, 1.12F, 1.0F), 0.25F);
        } else {
            colour.add(new Vector3f(skyBrightness, skyBrightness, 1.0F).lerp(new Vector3f(1.0F), 0.35F).mul(skyLight));
            colour.lerp(GREY, 0.04F);
        }
        clamp(colour);
        colour.lerp(new Vector3f(brighten(colour.x), brighten(colour.y), brighten(colour.z)), VANILLA_DEFAULT_BRIGHTNESS);
        colour.lerp(GREY, 0.04F);
        clamp(colour);
        return 0xFF000000 | (int) (colour.z * 255.0F) << 16 | (int) (colour.y * 255.0F) << 8 | (int) (colour.x * 255.0F);
    }

    private static float brighten(float value) {
        float darkness = 1.0F - value;
        return 1.0F - darkness * darkness * darkness * darkness;
    }

    private static void clamp(Vector3f colour) {
        colour.set(Mth.clamp(colour.x, 0.0F, 1.0F), Mth.clamp(colour.y, 0.0F, 1.0F), Mth.clamp(colour.z, 0.0F, 1.0F));
    }
}
