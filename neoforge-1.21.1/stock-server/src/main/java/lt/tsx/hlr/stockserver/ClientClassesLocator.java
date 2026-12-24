package lt.tsx.hlr.stockserver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDependencyLocator;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * FML loads a jar in {@code mods} that provides a locator into its service layer and then skips it as a mod, so this jar carries nothing else.
 * FML builds the {@code minecraft} module while mods are being located: the server's Minecraft jar, then the NeoForge server jar from the
 * folder named by the {@code libraryDirectory} property. It reads that property again at every lookup. This locator runs before FML's own
 * ({@link #getPriority()} is above its), points the property at a folder whose NeoForge server jar also carries the client classes, and
 * {@link #scanMods} puts the property back once every locator has run.
 */
public final class ClientClassesLocator implements IModFileCandidateLocator, IDependencyLocator {
    private static final Logger LOGGER = LoggerFactory.getLogger("hlr");
    private static final String LIBRARY_DIRECTORY = "libraryDirectory";
    private static String serverLibraryDirectory;

    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        if (!FMLLoader.isProduction() || FMLLoader.getDist() != Dist.DEDICATED_SERVER) return;
        Path cache = FMLLoader.getGamePath().resolve("hlr-minecraft-client");
        long start = System.nanoTime();
        try {
            ClientRuntimeFiles files = ClientRuntimeFiles.ensure(cache, Path.of(System.getProperty(LIBRARY_DIRECTORY)), FMLLoader.versionInfo());
            pipeline.addPath(List.of(files.drawingLibraries()), ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
            serverLibraryDirectory = System.getProperty(LIBRARY_DIRECTORY);
            System.setProperty(LIBRARY_DIRECTORY, files.libraryDirectory().toString());
            LOGGER.info("Minecraft client classes ready in {} in {} ms", cache, (System.nanoTime() - start) / 1_000_000);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Could not fetch the Minecraft client classes into {}; the server starts without pictures and tries again at the next start", cache, e);
        }
    }

    @Override
    public void scanMods(List<IModFile> loadedMods, IDiscoveryPipeline pipeline) {
        if (serverLibraryDirectory != null) System.setProperty(LIBRARY_DIRECTORY, serverLibraryDirectory);
    }

    @Override
    public int getPriority() {
        return HIGHEST_SYSTEM_PRIORITY + 1;
    }
}
