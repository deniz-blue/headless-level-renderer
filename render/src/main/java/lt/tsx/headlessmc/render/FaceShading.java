package lt.tsx.headlessmc.render;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.model.lighting.QuadLighter;
import org.joml.Vector3f;
import org.joml.Vector3fc;

public record FaceShading(boolean constantAmbientLight) {
    private static final Vector3fc DIFFUSE_LIGHT_0 = new Vector3f(0.2F, 1.0F, -0.7F).normalize();
    private static final Vector3fc DIFFUSE_LIGHT_1 = new Vector3f(-0.2F, 1.0F, 0.7F).normalize();
    private static final Vector3fc NETHER_DIFFUSE_LIGHT_1 = new Vector3f(-0.2F, -1.0F, 0.7F).normalize();
    private static final Vector3fc UP = new Vector3f(0.0F, 1.0F, 0.0F);

    public static FaceShading of(Level level) {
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

    // Veil's block_brightness, which Sable's client shader applies to sub-level faces by the way they face in the world.
    float shadeFacingWorld(Vector3fc normal) {
        return cube(-normal.y()) * shade(Direction.DOWN, true) + cube(normal.y()) * shade(Direction.UP, true)
            + square(-normal.z()) * shade(Direction.NORTH, true) + square(normal.z()) * shade(Direction.SOUTH, true)
            + square(-normal.x()) * shade(Direction.WEST, true) + square(normal.x()) * shade(Direction.EAST, true);
    }

    private static float square(float value) {
        return value > 0.0F ? value * value : 0.0F;
    }

    private static float cube(float value) {
        return value > 0.0F ? value * value * value : 0.0F;
    }

    public float shade(float normalX, float normalY, float normalZ, boolean shade) {
        if (!shade) return constantAmbientLight ? 0.9F : 1.0F;
        return QuadLighter.calculateShade(normalX, normalY, normalZ, constantAmbientLight);
    }

    // Lighting.setupLevel and setupNetherLevel's light directions; catnip's ShadeSeparatingSuperByteBuffer shades Create's block entity models and contraptions by them instead of the block face shade, and lights unshaded quads as if they faced up.
    public float diffuseLight(Vector3fc normal, boolean shade) {
        Vector3fc lit = shade ? normal : UP;
        Vector3fc secondLight = constantAmbientLight ? NETHER_DIFFUSE_LIGHT_1 : DIFFUSE_LIGHT_1;
        return Math.min(1.0F, (Math.max(0.0F, DIFFUSE_LIGHT_0.dot(lit)) + Math.max(0.0F, secondLight.dot(lit))) * 0.6F + 0.4F);
    }
}
