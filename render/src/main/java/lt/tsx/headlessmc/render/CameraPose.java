package lt.tsx.headlessmc.render;

import net.minecraft.world.phys.Vec3;

public record CameraPose(
    double x,
    double y,
    double z,
    float yaw,
    float pitch
) {
    public CameraPose {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(yaw)) throw new IllegalArgumentException("camera values must be finite");
        if (!(Math.abs(pitch) <= 90.0F)) throw new IllegalArgumentException("pitch must be within -90..90");
    }

    Vec3 position() {
        return new Vec3(x, y, z);
    }
}
