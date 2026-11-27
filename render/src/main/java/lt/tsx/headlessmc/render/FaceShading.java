package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;

record FaceShading(boolean constantAmbientLight) {
    static FaceShading of(Level level) {
        return new FaceShading(DimensionSpecialEffects.forType(level.dimensionType()).constantAmbientLight());
    }

    float shade(Direction direction, boolean shade) {
        if (!shade) return constantAmbientLight ? 0.9F : 1.0F;
        return switch (direction) {
            case DOWN -> constantAmbientLight ? 0.9F : 0.5F;
            case UP -> constantAmbientLight ? 0.9F : 1.0F;
            case NORTH, SOUTH -> 0.8F;
            case WEST, EAST -> 0.6F;
        };
    }

    float shade(float normalX, float normalY, float normalZ, boolean shade) {
        if (!shade) return constantAmbientLight ? 0.9F : 1.0F;
        return QuadLighter.calculateShade(normalX, normalY, normalZ, constantAmbientLight);
    }
}
