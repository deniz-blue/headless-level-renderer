package lt.tsx.headlessmc.render.server;

import com.mojang.logging.LogUtils;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

final class CreateClientSetupOnServer {
    private static final Logger LOGGER = LogUtils.getLogger();

    private CreateClientSetupOnServer() {
    }

    static void runIfCreateLoaded(Minecraft minecraft) {
        if (!ModList.get().isLoaded("create")) return;
        attempt("Minecraft timer for partial ticks", () -> minecraft.timer = new DeltaTracker.Timer(20.0F, 0L, target -> target));
        attempt("Gui with a closed debug overlay for KineticDebugger", () -> giveClosedDebugOverlay(minecraft));
        attempt("Flywheel partial model events", CreateClientSetupOnServer::listenForPartialModelEvents);
        attempt("CreateClient.clientInit", () -> invokeStatic("com.simibubi.create.CreateClient", "clientInit", new Class<?>[] {net.neoforged.fml.event.lifecycle.FMLClientSetupEvent.class}, (Object) null));
        attempt("Registrate block entity renderers", CreateClientSetupOnServer::registerRegistrateRenderers);
        attempt("AnimationTickHolder ticking", CreateClientSetupOnServer::tickAnimationsWithServer);
    }

    private static void giveClosedDebugOverlay(Minecraft minecraft) throws ReflectiveOperationException {
        Object gui = allocateWithoutConstructor(net.minecraft.client.gui.Gui.class);
        setField(net.minecraft.client.gui.Gui.class, gui, "debugOverlay", allocateWithoutConstructor(net.minecraft.client.gui.components.DebugScreenOverlay.class));
        setField(Minecraft.class, minecraft, "gui", gui);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object allocateWithoutConstructor(Class<?> type) throws ReflectiveOperationException {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return ((sun.misc.Unsafe) field.get(null)).allocateInstance(type);
    }

    private static void listenForPartialModelEvents() throws ReflectiveOperationException {
        Class<?> handler = Class.forName("dev.engine_room.flywheel.lib.model.baked.PartialModelEventHandler");
        Method registerAdditional = handler.getMethod("onRegisterAdditional", ModelEvent.RegisterAdditional.class);
        Method bakingCompleted = handler.getMethod("onBakingCompleted", ModelEvent.BakingCompleted.class);
        IEventBus bus = ModList.get().getModContainerById("create").orElseThrow().getEventBus();
        bus.addListener((ModelEvent.RegisterAdditional event) -> invoke(registerAdditional, null, event));
        bus.addListener((ModelEvent.BakingCompleted event) -> invoke(bakingCompleted, null, event));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerRegistrateRenderers() throws ReflectiveOperationException {
        Field registrateField = Class.forName("com.simibubi.create.Create").getDeclaredField("REGISTRATE");
        registrateField.setAccessible(true);
        Object registrate = registrateField.get(null);
        Class<?> abstractRegistrate = Class.forName("com.tterrag.registrate.AbstractRegistrate");
        Class<?> blockEntityBuilder = Class.forName("com.tterrag.registrate.builders.BlockEntityBuilder");
        Field registrations = abstractRegistrate.getDeclaredField("registrations");
        registrations.setAccessible(true);
        com.google.common.collect.Table<Object, String, Object> table = (com.google.common.collect.Table<Object, String, Object>) registrations.get(registrate);
        Field rendererField = blockEntityBuilder.getDeclaredField("renderer");
        rendererField.setAccessible(true);
        int registered = 0;
        for (Object registration : table.values()) {
            Object builder = builderOf(registration);
            if (!blockEntityBuilder.isInstance(builder)) continue;
            Object renderer = rendererField.get(builder);
            if (renderer == null) continue;
            BlockEntityType<?> type = (BlockEntityType<?>) Class.forName("com.tterrag.registrate.builders.Builder").getMethod("getEntry").invoke(builder);
            Object factory = ((Supplier<?>) renderer).get();
            Method apply = factory.getClass().getMethod("apply", Object.class);
            apply.setAccessible(true);
            BlockEntityRenderers.register((BlockEntityType) type, (BlockEntityRendererProvider) context -> (BlockEntityRenderer) invoke(apply, factory, context));
            registered++;
        }
        LOGGER.info("Create on server: {} Registrate block entity renderers registered", registered);
    }

    private static Object builderOf(Object registration) throws ReflectiveOperationException {
        Field creator = registration.getClass().getDeclaredField("creator");
        creator.setAccessible(true);
        Object lazySupplier = onlyCapture(creator.get(registration));
        Field delegate = lazySupplier.getClass().getDeclaredField("delegate");
        delegate.setAccessible(true);
        return onlyCapture(delegate.get(lazySupplier));
    }

    private static Object onlyCapture(Object lambda) throws IllegalAccessException {
        Field[] fields = lambda.getClass().getDeclaredFields();
        if (fields.length != 1) throw new IllegalStateException(lambda.getClass() + " captures " + fields.length + " values");
        fields[0].setAccessible(true);
        return fields[0].get(lambda);
    }

    private static void tickAnimationsWithServer() throws ReflectiveOperationException {
        Method tick = Class.forName("net.createmod.catnip.animation.AnimationTickHolder").getMethod("tick");
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> invoke(tick, null));
    }

    private static void invokeStatic(String className, String method, Class<?>[] parameters, Object... arguments) throws ReflectiveOperationException {
        Class.forName(className).getMethod(method, parameters).invoke(null, arguments);
    }

    private static Object invoke(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void attempt(String step, ThrowingStep body) {
        try {
            body.run();
            LOGGER.info("Create on server: {} done", step);
        } catch (Throwable e) {
            LOGGER.error("Create on server: {} failed", step, e);
        }
    }

    private interface ThrowingStep {
        void run() throws Exception;
    }
}
