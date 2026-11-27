package lt.tsx.headlessmc.render;

final class ViewCamera extends net.minecraft.client.Camera {
    ViewCamera(Camera camera) {
        setPosition(camera.x(), camera.y(), camera.z());
        setRotation(camera.yaw(), camera.pitch());
    }
}
