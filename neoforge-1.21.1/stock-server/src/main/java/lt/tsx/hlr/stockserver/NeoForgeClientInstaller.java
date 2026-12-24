package lt.tsx.hlr.stockserver;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lt.tsx.hlr.install.HttpDownloads;
import lt.tsx.hlr.install.Installer;
import lt.tsx.hlr.install.RemoteFile;
import net.neoforged.fml.loading.VersionInfo;

final class NeoForgeClientInstaller {
    private static final String MAVEN = "https://maven.neoforged.net/releases/net/neoforged/neoforge/";
    private static final int INSTALLER_MINUTES = 10;

    record ClientJars(Path minecraft, Path resources) {
    }

    private NeoForgeClientInstaller() {
    }

    static ClientJars install(Path folder, VersionInfo versions) throws IOException {
        Files.createDirectories(folder);
        Path installer = downloadInstaller(folder, versions.neoForgeVersion());
        Files.writeString(folder.resolve("launcher_profiles.json"), "{\"profiles\":{},\"version\":3}");
        runInstaller(folder, installer);
        Path minecraft = folder.resolve("libraries/net/minecraft/client/" + versions.mcAndNeoFormVersion());
        return new ClientJars(
            minecraft.resolve("client-" + versions.mcAndNeoFormVersion() + "-srg.jar"),
            minecraft.resolve("client-" + versions.mcAndNeoFormVersion() + "-extra.jar"));
    }

    private static Path downloadInstaller(Path folder, String neoForgeVersion) throws IOException {
        String url = MAVEN + neoForgeVersion + "/neoforge-" + neoForgeVersion + "-installer.jar";
        Path jar = folder.resolve("neoforge-" + neoForgeVersion + "-installer.jar");
        String sha1 = new String(new HttpDownloads().fetch(URI.create(url + ".sha1")), StandardCharsets.UTF_8).trim();
        Installer.mojang(folder).download(List.of(new RemoteFile(URI.create(url), sha1, -1, jar)));
        return jar;
    }

    private static void runInstaller(Path folder, Path installer) throws IOException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path log = folder.resolve("neoforge-installer.log");
        Process process = new ProcessBuilder(java.toString(), "-jar", installer.toString(), "--install-client", folder.toString())
            .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!process.waitFor(INSTALLER_MINUTES, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new IOException("the NeoForge installer was still running after " + INSTALLER_MINUTES + " minutes, see " + log);
            }
            if (process.exitValue() != 0) throw new IOException("the NeoForge installer failed, see " + log);
        } catch (InterruptedException e) {
            process.destroy();
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while the NeoForge installer ran", e);
        }
    }
}
