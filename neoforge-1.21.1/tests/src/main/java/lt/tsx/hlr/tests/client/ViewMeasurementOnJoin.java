package lt.tsx.hlr.tests.client;

import lt.tsx.hlr.render.HeadlessLevelRenderer;
import lt.tsx.hlr.tests.ViewMeasurement;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = HeadlessLevelRenderer.MOD_ID, value = Dist.CLIENT)
public final class ViewMeasurementOnJoin {
    private static ViewMeasurement measurement;
    private static boolean measured;

    private ViewMeasurementOnJoin() {
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!measured && ViewMeasurement.isAsked() && minecraft.player != null && minecraft.level.hasChunkAt(minecraft.level.getSharedSpawnPos())) {
            measured = true;
            measurement = ViewMeasurement.start("client", minecraft.level);
        }
        if (measurement != null && !measurement.tick()) measurement = null;
    }
}
