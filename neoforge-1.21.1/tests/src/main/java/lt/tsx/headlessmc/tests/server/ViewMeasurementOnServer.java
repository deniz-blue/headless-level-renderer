package lt.tsx.headlessmc.tests.server;

import lt.tsx.headlessmc.server.HeadlessMcServer;
import lt.tsx.headlessmc.tests.ViewMeasurement;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = HeadlessMcServer.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ViewMeasurementOnServer {
    private static ViewMeasurement measurement;
    private static boolean measured;

    private ViewMeasurementOnServer() {
    }

    @SubscribeEvent
    public static void afterTick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        if (!measured) {
            measured = true;
            if (ViewMeasurement.isAsked()) measurement = ViewMeasurement.start("server", level);
        }
        if (measurement != null && !measurement.tick()) measurement = null;
    }
}
