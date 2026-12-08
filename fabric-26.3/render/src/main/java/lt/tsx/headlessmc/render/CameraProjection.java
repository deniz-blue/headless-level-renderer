package lt.tsx.headlessmc.render;

import lt.tsx.headlessmc.api.CameraPose;
import lt.tsx.headlessmc.api.LevelViewOptions;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

final class CameraProjection {
    static final float NEAR_PLANE = 0.05F;

    private CameraProjection() {
    }

    static float farPlane(LevelViewOptions options) {
        return options.distanceInBlocks() * 4.0F;
    }

    static Quaternionf orientation(CameraPose pose) {
        return new Quaternionf().rotationYXZ((float) Math.PI - (float) Math.toRadians(pose.yaw()), (float) -Math.toRadians(pose.pitch()), 0.0F);
    }

    static Matrix4f viewRotation(CameraPose pose) {
        return new Matrix4f().rotation(orientation(pose).conjugate());
    }

    static Frustum frustum(CameraPose pose, LevelViewOptions options, int width, int height) {
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(options.fieldOfView()), (float) width / height, NEAR_PLANE, farPlane(options));
        Frustum frustum = new Frustum(viewRotation(pose), projection);
        frustum.prepare(pose.x(), pose.y(), pose.z());
        return frustum;
    }
}
