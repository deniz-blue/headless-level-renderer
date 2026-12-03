package lt.tsx.headlessmc.client.windowless;

import java.io.IOException;
import java.io.UncheckedIOException;
import lt.tsx.headlessmc.client.ClientAdapter;
import lt.tsx.headlessmc.http.HttpEndpoint;
import lt.tsx.headlessmc.render.LevelViews;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

@Mod(value = HeadlessMcClient.MOD_ID, dist = Dist.CLIENT)
public final class HeadlessMcClient {
    public static final String MOD_ID = "headlessmc";

    public HeadlessMcClient() {
        LevelViews.setClientLoopFollowsStreams(true);
        ClientAdapter adapter = ClientAdapter.start(HeadlessMcClient::keepLevelCurrent);
        Integer port = Integer.getInteger(HttpEndpoint.PORT_PROPERTY);
        if (port == null) return;
        try {
            adapter.startHttp(port, FMLPaths.GAMEDIR.get().toAbsolutePath());
        } catch (IOException e) {
            throw new UncheckedIOException("could not start the HTTP endpoint on port " + port, e);
        }
    }

    private static void keepLevelCurrent() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        minecraft.noRender = true;
        // Minecraft applies received light data only from LevelRenderer.renderLevel, which noRender skips.
        minecraft.level.pollLightUpdates();
        minecraft.level.getChunkSource().getLightEngine().runLightUpdates();
        // Minecraft drops particles more than 32 blocks from the main camera, which only GameRenderer.renderLevel moves.
        Entity viewer = minecraft.getCameraEntity();
        if (viewer != null) minecraft.gameRenderer.getMainCamera().setup(minecraft.level, viewer, false, false, 1.0F);
    }
}
