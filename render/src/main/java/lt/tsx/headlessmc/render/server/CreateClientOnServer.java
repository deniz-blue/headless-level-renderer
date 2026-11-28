package lt.tsx.headlessmc.render.server;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

final class CreateClientOnServer {
    private CreateClientOnServer() {
    }

    static void giveClosedDebugOverlay(Minecraft minecraft) {
        try {
            Object gui = allocateWithoutConstructor(net.minecraft.client.gui.Gui.class);
            setField(net.minecraft.client.gui.Gui.class, gui, "debugOverlay", allocateWithoutConstructor(net.minecraft.client.gui.components.DebugScreenOverlay.class));
            setField(Minecraft.class, minecraft, "gui", gui);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not give the headless client a Gui", e);
        }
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

    static void tickAnimationsWithServer() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            if (!ModList.get().isLoaded("create") || Minecraft.getInstance() == null) return;
            try {
                Method tick = Class.forName("net.createmod.catnip.animation.AnimationTickHolder").getMethod("tick");
                tick.invoke(null);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("could not tick Create's animations", e);
            }
        });
    }
}
