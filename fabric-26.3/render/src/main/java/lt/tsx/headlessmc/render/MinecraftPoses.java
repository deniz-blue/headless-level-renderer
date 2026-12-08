package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import net.minecraft.world.phys.Vec3;

public final class MinecraftPoses {
    private MinecraftPoses() {
    }

    public static Vec3 positionOf(CameraPose pose) {
        return new Vec3(pose.x(), pose.y(), pose.z());
    }
}
