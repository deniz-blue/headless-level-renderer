package lt.tsx.headlessmc.render;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

final class ViewCamera extends net.minecraft.client.Camera {
    ViewCamera(Camera camera) {
        setPosition(camera.x(), camera.y(), camera.z());
        setRotation(camera.yaw(), camera.pitch());
    }

    ViewCamera(Vec3 position, Quaternionfc rotation) {
        setPosition(position);
        rotation().set(rotation);
    }
}
