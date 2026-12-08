package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.Description;
import net.minecraft.world.phys.Vec3;

@Description("Eye position in block coordinates, yaw and pitch in degrees as Minecraft uses them")
public record CameraPose(
    @Description("block x") double x,
    @Description("block y of the eye") double y,
    @Description("block z") double z,
    @Description("degrees; 0 looks south (+z), 90 looks west (-x)") float yaw,
    @Description("degrees, -90 straight up to 90 straight down") float pitch
) {
    public CameraPose {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(yaw)) throw new IllegalArgumentException("camera values must be finite");
        if (!(Math.abs(pitch) <= 90.0F)) throw new IllegalArgumentException("pitch must be within -90..90");
    }

    Vec3 position() {
        return new Vec3(x, y, z);
    }
}
