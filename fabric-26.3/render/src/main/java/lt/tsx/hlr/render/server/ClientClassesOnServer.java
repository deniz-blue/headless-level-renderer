package lt.tsx.hlr.render.server;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lt.tsx.hlr.install.DrawingClasspath;
import lt.tsx.hlr.install.Installer;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class ClientClassesOnServer implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger("hlr");
    private static volatile Path fetchedClientJar;
    private static final String CLIENT_MAIN_CLASS = "net/minecraft/client/Minecraft.class";

    public static Optional<Path> fetchedClientJar() {
        return Optional.ofNullable(fetchedClientJar);
    }

    @Override
    public void onLoad(String mixinPackage) {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.getEnvironmentType() != EnvType.SERVER) return;
        extractLwjglNativesInto(loader.getGameDir());
        FabricLauncher launcher = FabricLauncherBase.getLauncher();
        if (launcher.getResourceAsStream(CLIENT_MAIN_CLASS) != null) return;
        String version = loader.getModContainer("minecraft").orElseThrow().getMetadata().getVersion().getFriendlyString();
        Path cache = loader.getGameDir().resolve("hlr-minecraft-client");
        long start = System.nanoTime();
        try {
            DrawingClasspath.Fetched fetched = DrawingClasspath.fetchClientJarAndLibraries(Installer.mojang(cache), version);
            for (Path jar : fetched.classpath()) launcher.addToClassPath(jar);
            fetchedClientJar = fetched.classpath().getLast();
            LOGGER.info("Minecraft {} client classes added from {}: {} MB downloaded, {} ms", version, cache, fetched.downloadedBytes() / 1_000_000, (System.nanoTime() - start) / 1_000_000);
        } catch (IOException e) {
            LOGGER.error("Could not fetch the Minecraft {} client classes into {}; pictures will fail", version, cache, e);
        }
    }

    // LWJGL reads this once, when its Configuration class loads, and by default extracts under /tmp, which may be mounted noexec. Vanilla's system report warns about a named folder that does not exist.
    private static void extractLwjglNativesInto(Path gameDirectory) {
        Path natives = gameDirectory.resolve("hlr-minecraft-client").resolve("lwjgl-natives").toAbsolutePath();
        if (System.getProperties().putIfAbsent("org.lwjgl.system.SharedLibraryExtractPath", natives.toString()) == null) natives.toFile().mkdirs();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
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
