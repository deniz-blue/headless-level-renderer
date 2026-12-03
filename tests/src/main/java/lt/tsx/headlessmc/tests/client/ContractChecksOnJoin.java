package lt.tsx.headlessmc.tests.client;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.concurrent.TimeUnit;
import lt.tsx.headlessmc.api.Session;
import lt.tsx.headlessmc.client.ClientSessions;
import lt.tsx.headlessmc.client.windowless.HeadlessMcClient;
import lt.tsx.headlessmc.packets.SendPacket;
import lt.tsx.headlessmc.tests.ContractCheck;
import lt.tsx.headlessmc.tests.ContractChecks;
import lt.tsx.headlessmc.tests.Stage;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = HeadlessMcClient.MOD_ID, value = Dist.CLIENT)
public final class ContractChecksOnJoin {
    private static final String FLOOR_PROPERTY = "headlessmc.contractChecksFloor";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FIRST_HOTBAR_SLOT = 36;
    private static boolean started;

    private ContractChecksOnJoin() {
    }

    @SubscribeEvent
    public static void afterTick(ClientTickEvent.Post event) {
        String floor = System.getProperty(FLOOR_PROPERTY, "");
        Minecraft minecraft = Minecraft.getInstance();
        if (started || floor.isEmpty() || minecraft.player == null || minecraft.screen != null || ClientSessions.joined().isEmpty()) return;
        started = true;
        String[] xyz = floor.split(",");
        Stage stage = new Stage(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
        Session session = ClientSessions.joined().get();
        Thread.ofPlatform().name("Client contract checks").daemon().start(() -> runAll(session, stage));
    }

    private static void runAll(Session session, Stage stage) {
        int passed = 0;
        try {
            holdStone(session);
        } catch (Exception e) {
            LOGGER.error("Contract checks could not put stone in the hotbar", e);
            return;
        }
        for (ContractCheck check : ContractChecks.all()) {
            try {
                check.body().run(session, stage);
                passed++;
                LOGGER.info("Contract check {} passed", check.name());
            } catch (Exception | AssertionError e) {
                LOGGER.error("Contract check {} failed: {}", check.name(), e.toString(), e);
            }
        }
        LOGGER.info("Contract checks finished: {} of {} passed", passed, ContractChecks.all().size());
    }

    private static void holdStone(Session session) throws Exception {
        JsonObject stone = new JsonObject();
        stone.addProperty("id", "minecraft:stone");
        stone.addProperty("count", 64);
        JsonObject fields = new JsonObject();
        fields.addProperty("slotNum", FIRST_HOTBAR_SLOT);
        fields.add("itemStack", stone);
        session.perform(new SendPacket("minecraft:set_creative_mode_slot", fields)).toCompletableFuture().get(10, TimeUnit.SECONDS);
    }
}
