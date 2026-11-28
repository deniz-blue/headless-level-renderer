package lt.tsx.headlessmc.render.server;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class ClientClassesOnServer implements IMixinConfigPlugin {
    private List<String> serverMixins = null;
    private Set<String> clientMixins = Set.of();

    @Override
    public void onLoad(String mixinPackage) {
        if (FMLLoader.getDist() != Dist.DEDICATED_SERVER) return;
        if (FMLLoader.getLoadingModList().getModFileById("create") != null) {
            DistReportedToMods.reportClient();
            JsonObject config = readOwnConfig();
            serverMixins = names(config.getAsJsonArray("server"));
            clientMixins = Set.copyOf(names(config.getAsJsonArray("client")));
        }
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
        return !clientMixins.contains(mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1));
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return serverMixins;
    }

    private static JsonObject readOwnConfig() {
        try (InputStream in = ClientClassesOnServer.class.getResourceAsStream("/headlessmc-render.mixins.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> names(JsonArray array) {
        List<String> names = new ArrayList<>();
        array.forEach(name -> names.add(name.getAsString()));
        return names;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
