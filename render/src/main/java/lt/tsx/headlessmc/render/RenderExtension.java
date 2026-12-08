package lt.tsx.headlessmc.render;

import java.util.concurrent.CompletableFuture;
import lt.tsx.headlessmc.api.Extension;
import lt.tsx.headlessmc.api.Image;
import lt.tsx.headlessmc.api.Registry;
import lt.tsx.headlessmc.api.Session;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class RenderExtension implements Extension {
    @Override
    public void register(Registry registry) {
        registry.onRead(Picture.class, ServerLevel.class, (session, picture) -> {
            ServerLevel level = session.unwrap(ServerLevel.class).orElseThrow();
            return render(level, camera(session, picture), picture);
        });
        registry.onRead(Picture.class, ClientLevel.class, (session, picture) -> {
            ClientLevel level = session.unwrap(ClientLevel.class).orElseThrow(() -> new IllegalStateException(session.name() + " is not in a level"));
            return render(level, camera(session, picture), picture);
        });
    }

    private static CompletableFuture<Image> render(Level level, CameraPose pose, Picture picture) {
        LevelView view = LevelView.open(level);
        return view.createCamera(pose, picture.width(), picture.height(), picture.options().orElse(LevelViewOptions.DEFAULT)).render()
            .whenComplete((frame, failure) -> view.close())
            .thenApply(RenderedFrame::pixels);
    }

    private static CameraPose camera(Session session, Picture picture) {
        return picture.camera().orElseGet(() -> {
            Player player = session.unwrap(Player.class)
                .orElseThrow(() -> new IllegalArgumentException(session.name() + " has no player, so a Picture needs a camera"));
            Vec3 eyes = player.getEyePosition();
            return new CameraPose(eyes.x, eyes.y, eyes.z, player.getYRot(), player.getXRot());
        });
    }
}
