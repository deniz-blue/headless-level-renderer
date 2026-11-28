package lt.tsx.headlessmc.render.server;

import cpw.mods.modlauncher.Launcher;
import java.lang.reflect.Field;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.targets.CommonLaunchHandler;
import org.spongepowered.asm.mixin.MixinEnvironment;
import sun.misc.Unsafe;

public final class DistReportedToMods {
    private DistReportedToMods() {
    }

    public static boolean onDedicatedServer() {
        return Launcher.INSTANCE.environment().findLaunchHandler(FMLLoader.launcherHandlerName())
            .map(handler -> ((CommonLaunchHandler) handler).getDist().isDedicatedServer())
            .orElse(false);
    }

    static void reportClient() {
        for (MixinEnvironment.Phase phase : new MixinEnvironment.Phase[] {MixinEnvironment.Phase.PREINIT, MixinEnvironment.Phase.INIT, MixinEnvironment.Phase.DEFAULT}) {
            setField(MixinEnvironment.getEnvironment(phase), MixinEnvironment.class, "side", MixinEnvironment.Side.CLIENT);
        }
        report(Dist.CLIENT);
    }

    public static void reportRealDist() {
        if (onDedicatedServer() && FMLLoader.getDist() != Dist.DEDICATED_SERVER) report(Dist.DEDICATED_SERVER);
        reportClientLoading(false);
    }

    public static void reportClientLoading(boolean loading) {
        try {
            Field field = Class.forName("net.neoforged.neoforge.client.loading.ClientModLoader").getDeclaredField("loading");
            field.setAccessible(true);
            field.setBoolean(null, loading);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not set ClientModLoader.loading", e);
        }
    }

    public static boolean reportingClientOnServer() {
        return onDedicatedServer() && FMLEnvironment.dist == Dist.CLIENT;
    }

    private static void report(Dist dist) {
        setField(null, FMLLoader.class, "dist", dist);
        setField(null, FMLEnvironment.class, "dist", dist);
    }

    private static void setField(Object target, Class<?> owner, String name, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            Unsafe unsafe = unsafe();
            if (target == null) unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), value);
            else unsafe.putObject(target, unsafe.objectFieldOffset(field), value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not set " + owner.getName() + "." + name, e);
        }
    }

    private static Unsafe unsafe() throws ReflectiveOperationException {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (Unsafe) field.get(null);
    }
}
