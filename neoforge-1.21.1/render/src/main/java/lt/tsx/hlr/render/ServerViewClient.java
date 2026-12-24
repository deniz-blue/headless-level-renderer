package lt.tsx.hlr.render;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class ServerViewClient implements AutoCloseable {
    private final Minecraft minecraft = Minecraft.getInstance();
    private final @Nullable ServerViewCameraPlayer player;

    ServerViewClient(Level viewed) {
        if (minecraft.player != null || !(viewed instanceof ServerLevel server)) {
            player = null;
            return;
        }
        ServerViewClientLevel level = ServerViewClientLevel.of(server);
        player = ServerViewCameraPlayer.in(server, level);
        minecraft.level = level;
        minecraft.player = player;
        minecraft.cameraEntity = player;
    }

    void lookFrom(Camera camera) {
        if (player == null) return;
        Vec3 eye = camera.getPosition();
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z, camera.getYRot(), camera.getXRot());
    }

    @Override
    public void close() {
        if (player == null) return;
        minecraft.cameraEntity = null;
        minecraft.player = null;
        minecraft.level = null;
    }
}
