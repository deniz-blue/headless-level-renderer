package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

final class PosedMinecraftCamera extends net.minecraft.client.Camera {
    PosedMinecraftCamera(CameraPose pose) {
        setPosition(pose.x(), pose.y(), pose.z());
        setRotation(pose.yaw(), pose.pitch());
    }

    PosedMinecraftCamera(Vec3 position, Quaternionfc rotation) {
        setPosition(position);
        rotation().set(rotation);
    }
}
