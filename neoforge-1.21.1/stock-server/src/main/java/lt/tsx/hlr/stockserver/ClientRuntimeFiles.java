package lt.tsx.hlr.stockserver;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import lt.tsx.hlr.install.DrawingClasspath;
import lt.tsx.hlr.install.Installer;
import net.neoforged.fml.loading.MavenCoordinate;
import net.neoforged.fml.loading.VersionInfo;

record ClientRuntimeFiles(Path libraryDirectory, Path drawingLibraries) {

    static ClientRuntimeFiles ensure(Path cache, Path serverLibraryDirectory, VersionInfo versions) throws IOException {
        Path libraryDirectory = cache.resolve("libraries");
        Path drawingLibraries = cache.resolve("hlr-drawing-libraries.jar");
        MavenCoordinate neoForgeServer = new MavenCoordinate("net.neoforged", "neoforge", "", "server", versions.neoForgeVersion());
        Path neoForgeServerWithClient = libraryDirectory.resolve(neoForgeServer.toRelativeRepositoryPath());
        if (!Files.isRegularFile(neoForgeServerWithClient) || !Files.isRegularFile(drawingLibraries)) {
            build(cache, serverLibraryDirectory, versions, neoForgeServer, neoForgeServerWithClient, drawingLibraries);
        }
        for (String classifier : List.of("srg", "extra")) {
            MavenCoordinate server = new MavenCoordinate("net.minecraft", "server", "", classifier, versions.mcAndNeoFormVersion());
            link(libraryDirectory.resolve(server.toRelativeRepositoryPath()), serverLibraryDirectory.resolve(server.toRelativeRepositoryPath()));
        }
        return new ClientRuntimeFiles(libraryDirectory, drawingLibraries);
    }

    private static void build(Path cache, Path serverLibraryDirectory, VersionInfo versions, MavenCoordinate neoForgeServer, Path neoForgeServerWithClient, Path drawingLibraries) throws IOException {
        Path work = cache.resolve("download");
        if (Files.exists(work)) deleteTree(work);
        Path serverMinecraft = serverLibraryDirectory.resolve(new MavenCoordinate("net.minecraft", "server", "", "srg", versions.mcAndNeoFormVersion()).toRelativeRepositoryPath());
        List<Path> libraries = DrawingClasspath.fetchLibraries(Installer.mojang(work), versions.mcVersion()).classpath();
        NeoForgeClientInstaller.ClientJars client = NeoForgeClientInstaller.install(work, versions);
        Files.createDirectories(neoForgeServerWithClient.getParent());
        writeServerJarWithClient(neoForgeServerWithClient, serverMinecraft, serverLibraryDirectory.resolve(neoForgeServer.toRelativeRepositoryPath()), client);
        writeDrawingLibraries(drawingLibraries, libraries);
        deleteTree(work);
    }

    private static void writeServerJarWithClient(Path output, Path serverMinecraft, Path neoForgeServer, NeoForgeClientInstaller.ClientJars client) throws IOException {
        Path partial = output.resolveSibling(output.getFileName() + ".part");
        Set<String> written = new HashSet<>();
        Set<String> serverClasses = new HashSet<>();
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(partial));
             JarFile server = new JarFile(serverMinecraft.toFile());
             JarFile neoForgeJar = new JarFile(neoForgeServer.toFile());
             JarFile minecraft = new JarFile(client.minecraft().toFile());
             JarFile resources = new JarFile(client.resources().toFile())) {
            server.stream().forEach(entry -> serverClasses.add(entry.getName()));
            copy(neoForgeJar, out, written, name -> true);
            copy(minecraft, out, written, name -> name.endsWith(".class") && !serverClasses.contains(name));
            copy(resources, out, written, name -> name.startsWith("assets/"));
        }
        Files.move(partial, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void writeDrawingLibraries(Path output, List<Path> libraries) throws IOException {
        Path partial = output.resolveSibling(output.getFileName() + ".part");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("FMLModType", "GAMELIBRARY");
        manifest.getMainAttributes().putValue("Automatic-Module-Name", "hlr_drawing_libraries");
        Set<String> written = new HashSet<>();
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(partial), manifest)) {
            for (Path library : libraries) {
                try (JarFile file = new JarFile(library.toFile())) {
                    copy(file, out, written, name -> !name.startsWith("META-INF/") && !name.equals("module-info.class"));
                }
            }
        }
        Files.move(partial, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void copy(JarFile from, JarOutputStream out, Set<String> written, Predicate<String> wanted) throws IOException {
        for (var entries = from.entries(); entries.hasMoreElements();) {
            JarEntry entry = entries.nextElement();
            if (entry.isDirectory() || !wanted.test(entry.getName()) || !written.add(entry.getName())) continue;
            out.putNextEntry(new JarEntry(entry.getName()));
            try (InputStream in = from.getInputStream(entry)) {
                in.transferTo(out);
            }
            out.closeEntry();
        }
    }

    private static void link(Path link, Path target) throws IOException {
        Files.createDirectories(link.getParent());
        Files.deleteIfExists(link);
        Files.createSymbolicLink(link, target.toAbsolutePath());
    }

    private static void deleteTree(Path folder) throws IOException {
        try (var paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
