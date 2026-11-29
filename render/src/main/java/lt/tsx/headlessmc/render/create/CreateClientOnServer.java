package lt.tsx.headlessmc.render.create;

import com.simibubi.create.CreateClient;
import dev.engine_room.flywheel.lib.model.baked.PartialModelEventHandler;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.StitchedSprite;
import net.createmod.catnip.render.SuperByteBufferCache;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.DeferredWorkQueue;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class CreateClientOnServer {
    private static volatile boolean settingUp;

    private CreateClientOnServer() {
    }

    public static void listen(IEventBus modBus) {
        modBus.addListener(ModelEvent.RegisterAdditional.class, PartialModelEventHandler::onRegisterAdditional);
        modBus.addListener(ModelEvent.BakingCompleted.class, PartialModelEventHandler::onBakingCompleted);
        modBus.addListener(TextureAtlasStitchedEvent.class, event -> StitchedSprite.onTextureStitchPost(event.getAtlas()));
        modBus.addListener(FMLCommonSetupEvent.class, event -> startCreateClient());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (Minecraft.getInstance() != null) AnimationTickHolder.tick();
        });
    }

    public static boolean isSettingUp() {
        return settingUp;
    }

    private static void startCreateClient() {
        settingUp = true;
        try {
            setUpCreateClient();
        } finally {
            settingUp = false;
        }
    }

    private static void setUpCreateClient() {
        ModContainer create = ModList.get().getModContainerById("create").orElseThrow();
        IEventBus createBus = create.getEventBus();
        SuperByteBufferCache.getInstance().registerCompartment(CachedBuffers.GENERIC_BLOCK);
        new CreateClient(createBus);
        DeferredWorkQueue work = new DeferredWorkQueue("Create client setup on the server");
        createBus.post(new FMLClientSetupEvent(create, work));
        work.runTasks();
        createBus.post(new EntityRenderersEvent.RegisterRenderers());
    }
}
