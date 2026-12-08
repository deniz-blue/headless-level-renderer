package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import net.minecraft.world.phys.Vec3;

final class MinecraftPoses {
    private MinecraftPoses() {
    }

    static Vec3 positionOf(CameraPose pose) {
        return new Vec3(pose.x(), pose.y(), pose.z());
    }
}
