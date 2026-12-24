package lt.tsx.hlr.render.server;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class ClientClassesOnServer implements IMixinConfigPlugin {
    public static boolean areInstalled() {
        // NeoForge's server jar carries some client classes of its own, so the one looked for is one it lacks.
        return Files.exists(FMLLoader.getLoadingModList().getModFileById("minecraft").getFile()
            .findResource("net", "minecraft", "client", "renderer", "blockentity", "BlockEntityRenderDispatcher.class"));
    }

    @Override
    public void onLoad(String mixinPackage) {
        if (FMLLoader.getDist() != Dist.DEDICATED_SERVER || !areInstalled()) return;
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
        return areInstalled();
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
