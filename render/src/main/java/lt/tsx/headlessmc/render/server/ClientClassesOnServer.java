package lt.tsx.headlessmc.render.server;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class ClientClassesOnServer implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {
        if (FMLLoader.getDist() != Dist.DEDICATED_SERVER) return;
        ILaunchPluginService distCleaner = Launcher.INSTANCE.environment().findLaunchPlugin("runtimedistcleaner")
            .orElseThrow(() -> new IllegalStateException("FML has no runtimedistcleaner launch plugin"));
        try {
            distCleaner.getClass().getMethod("setDistribution", Dist.class).invoke(distCleaner, (Object) null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not turn off FML's runtime dist cleaner", e);
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".FlywheelPoseStackMixin")) return FMLLoader.getLoadingModList().getModFileById("flywheel") != null;
        if (mixinClassName.endsWith(".PonderLightDirectionsMixin")) return FMLLoader.getLoadingModList().getModFileById("ponder") != null;
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
