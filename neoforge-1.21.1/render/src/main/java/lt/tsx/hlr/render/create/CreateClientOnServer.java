package lt.tsx.hlr.render.create;

import com.mojang.logging.LogUtils;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.AbstractRegistrate;
import dev.engine_room.flywheel.lib.model.baked.PartialModelEventHandler;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
import net.neoforged.neoforgespi.language.IModInfo;
import org.slf4j.Logger;

public final class CreateClientOnServer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> MODS_WITH_CLIENT_REGISTRATIONS = ConcurrentHashMap.newKeySet();
    private static volatile boolean settingUp;

    private CreateClientOnServer() {
    }

    public static void listen(IEventBus modBus) {
        modBus.addListener(ModelEvent.RegisterAdditional.class, PartialModelEventHandler::onRegisterAdditional);
        modBus.addListener(ModelEvent.BakingCompleted.class, PartialModelEventHandler::onBakingCompleted);
        modBus.addListener(TextureAtlasStitchedEvent.class, event -> StitchedSprite.onTextureStitchPost(event.getAtlas()));
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(CreateClientOnServer::startCreateClients));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (Minecraft.getInstance() != null) AnimationTickHolder.tick();
        });
    }

    public static void forgetCachedBuffers() {
        SuperByteBufferCache.getInstance().invalidate();
    }

    public static boolean isSettingUp() {
        return settingUp;
    }

    public static boolean adoptsClientRegistrationsOf(AbstractRegistrate<?> registrate) {
        String mod = registrate.getModid();
        if (!(registrate instanceof CreateRegistrate) && ModList.get().getMods().stream().noneMatch(info -> info.getModId().equals(mod) && needsCreate(info))) {
            return false;
        }
        MODS_WITH_CLIENT_REGISTRATIONS.add(mod);
        return true;
    }

    private static boolean needsCreate(IModInfo mod) {
        return mod.getModId().equals("create") || mod.getDependencies().stream()
            .anyMatch(dependency -> dependency.getModId().equals("create") && dependency.getType() == IModInfo.DependencyType.REQUIRED);
    }

    private static void startCreateClients() {
        settingUp = true;
        try {
            setUpCreateClient();
            Set<String> addons = new LinkedHashSet<>(MODS_WITH_CLIENT_REGISTRATIONS);
            ModList.get().getMods().stream().filter(CreateClientOnServer::needsCreate).forEach(mod -> addons.add(mod.getModId()));
            addons.remove("create");
            addons.forEach(mod -> ModList.get().getModContainerById(mod).ifPresent(CreateClientOnServer::setUpAddonClient));
        } finally {
            settingUp = false;
        }
    }

    private static void setUpCreateClient() {
        ModContainer create = ModList.get().getModContainerById("create").orElseThrow();
        SuperByteBufferCache.getInstance().registerCompartment(CachedBuffers.GENERIC_BLOCK);
        new CreateClient(create.getEventBus());
        postClientSetup(create);
    }

    // The addon's own client entry point also listens to game events, which would then run on the server.
    private static void setUpAddonClient(ModContainer addon) {
        try {
            ClientAssetClasses.initialise(addon.getModInfo());
            postClientSetup(addon);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Client setup of {} failed; level views may draw some of its blocks wrong", addon.getModId(), e);
        }
    }

    private static void postClientSetup(ModContainer mod) {
        IEventBus bus = mod.getEventBus();
        if (bus == null) return;
        DeferredWorkQueue work = new DeferredWorkQueue("Client setup of " + mod.getModId() + " on the server");
        bus.post(new FMLClientSetupEvent(mod, work));
        work.runTasks();
        bus.post(new EntityRenderersEvent.RegisterRenderers());
    }
}
