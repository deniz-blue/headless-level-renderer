package lt.tsx.hlr.client.windowless;

import lt.tsx.hlr.render.LevelViews;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = WindowlessClient.MOD_ID, dist = Dist.CLIENT)
public final class WindowlessClient {
    public static final String MOD_ID = "hlr_windowless_client";

    public WindowlessClient() {
        LevelViews.setClientLoopFollowsStreams(true);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> keepLevelCurrent());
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
