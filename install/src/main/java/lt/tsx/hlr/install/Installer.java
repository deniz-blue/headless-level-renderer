package lt.tsx.hlr.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

public final class Installer {
    public static final URI MOJANG_MANIFEST = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    public static final URI MOJANG_RESOURCES = URI.create("https://resources.download.minecraft.net/");
    private static final int DOWNLOAD_THREADS = 8;

    private final Path root;
    private final Downloads downloads;
    private final OperatingSystem system;
    private final URI manifest;
    private final URI resources;

    public Installer(Path root, Downloads downloads, OperatingSystem system, URI manifest, URI resources) {
        this.root = root;
        this.downloads = downloads;
        this.system = system;
        this.manifest = manifest;
        this.resources = resources;
    }

    public static Installer mojang(Path root) {
        return new Installer(root, new HttpDownloads(), OperatingSystem.current(), MOJANG_MANIFEST, MOJANG_RESOURCES);
    }

    public Installation install(String version) throws IOException {
        InstallPlan plan = plan(version);
        download(plan.files());
        return plan.installation();
    }

    public InstallPlan plan(String version) throws IOException {
        JsonObject versionJson = versionJsonFromManifest(version);
        InstallPlan runtime = clientRuntime(version, versionJson);
        List<RemoteFile> files = new ArrayList<>(runtime.files());
        Path assets = root.resolve("assets");
        JsonObject indexEntry = versionJson.getAsJsonObject("assetIndex");
        String indexId = indexEntry.get("id").getAsString();
        JsonObject index = parse(fetchVerified(remote(indexEntry, assets.resolve("indexes").resolve(indexId + ".json"))));
        for (var object : index.getAsJsonObject("objects").entrySet()) {
            String hash = object.getValue().getAsJsonObject().get("hash").getAsString();
            String path = hash.substring(0, 2) + "/" + hash;
            files.add(new RemoteFile(resources.resolve(path), hash, object.getValue().getAsJsonObject().get("size").getAsLong(), assets.resolve("objects").resolve(path)));
        }
        Installation installation = new Installation(version, runtime.installation().classpath(), versionJson.get("mainClass").getAsString(), assets, indexId);
        return new InstallPlan(installation, distinct(files));
    }

    public InstallPlan planClientRuntime(String version) throws IOException {
        Optional<JsonObject> cached = cachedVersionJson(version);
        return clientRuntime(version, cached.isPresent() ? cached.get() : versionJsonFromManifest(version));
    }

    private Optional<JsonObject> cachedVersionJson(String version) {
        try {
            return Optional.of(parse(Files.readAllBytes(versionFolder(version).resolve(version + ".json"))));
        } catch (IOException | JsonParseException | IllegalStateException e) {
            return Optional.empty();
        }
    }

    private Path versionFolder(String version) {
        return root.resolve("versions").resolve(version);
    }

    private JsonObject versionJsonFromManifest(String version) throws IOException {
        JsonObject listing = parse(downloads.fetch(manifest));
        JsonObject entry = versionEntry(listing, version);
        return parse(fetchVerified(new RemoteFile(URI.create(entry.get("url").getAsString()), entry.get("sha1").getAsString(), -1,
            versionFolder(version).resolve(version + ".json"))));
    }

    private InstallPlan clientRuntime(String version, JsonObject versionJson) {
        List<RemoteFile> files = new ArrayList<>();
        List<Path> classpath = new ArrayList<>();
        for (JsonElement element : versionJson.getAsJsonArray("libraries")) {
            JsonObject library = element.getAsJsonObject();
            if (!allowed(library.getAsJsonArray("rules"))) continue;
            JsonObject artifact = library.getAsJsonObject("downloads").getAsJsonObject("artifact");
            if (artifact == null) continue;
            RemoteFile file = remote(artifact, root.resolve("libraries").resolve(artifact.get("path").getAsString()));
            files.add(file);
            classpath.add(file.path());
        }
        RemoteFile client = remote(versionJson.getAsJsonObject("downloads").getAsJsonObject("client"), versionFolder(version).resolve(version + ".jar"));
        files.add(client);
        classpath.add(client.path());
        Path assets = root.resolve("assets");
        String indexId = versionJson.getAsJsonObject("assetIndex").get("id").getAsString();
        Installation installation = new Installation(version, classpath, versionJson.get("mainClass").getAsString(), assets, indexId);
        return new InstallPlan(installation, distinct(files));
    }

    public void download(List<RemoteFile> files) throws IOException {
        ExecutorService threads = Executors.newFixedThreadPool(DOWNLOAD_THREADS);
        try {
            List<Future<?>> pending = new ArrayList<>();
            for (RemoteFile file : files) {
                pending.add(threads.submit(() -> {
                    try {
                        fetchVerified(file);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }));
            }
            for (Future<?> future : pending) future.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UncheckedIOException io) throw io.getCause();
            throw new IOException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while downloading", e);
        } finally {
            threads.shutdownNow();
        }
    }

    private byte[] fetchVerified(RemoteFile file) throws IOException {
        if (Files.isRegularFile(file.path())) {
            byte[] existing = Files.readAllBytes(file.path());
            if (sha1(existing).equals(file.sha1())) return existing;
        }
        byte[] bytes = downloads.fetch(file.uri());
        String actual = sha1(bytes);
        if (!actual.equals(file.sha1())) throw new IOException(file.uri() + " has SHA-1 " + actual + ", expected " + file.sha1());
        if (file.size() >= 0 && bytes.length != file.size()) throw new IOException(file.uri() + " has " + bytes.length + " bytes, expected " + file.size());
        Files.createDirectories(file.path().getParent());
        Path partial = file.path().resolveSibling(file.path().getFileName() + ".part");
        Files.write(partial, bytes);
        Files.move(partial, file.path(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return bytes;
    }

    private JsonObject versionEntry(JsonObject listing, String version) {
        for (JsonElement element : listing.getAsJsonArray("versions")) {
            if (element.getAsJsonObject().get("id").getAsString().equals(version)) return element.getAsJsonObject();
        }
        throw new IllegalArgumentException("the version manifest has no version " + version);
    }

    private boolean allowed(JsonArray rules) {
        if (rules == null) return true;
        boolean allowed = false;
        for (JsonElement element : rules) {
            JsonObject rule = element.getAsJsonObject();
            if (ruleApplies(rule)) allowed = rule.get("action").getAsString().equals("allow");
        }
        return allowed;
    }

    private boolean ruleApplies(JsonObject rule) {
        if (rule.has("features")) return false;
        if (!rule.has("os")) return true;
        JsonObject os = rule.getAsJsonObject("os");
        return !os.has("name") || os.get("name").getAsString().equals(system.manifestName());
    }

    private static RemoteFile remote(JsonObject download, Path path) {
        return new RemoteFile(URI.create(download.get("url").getAsString()), download.get("sha1").getAsString(), download.get("size").getAsLong(), path);
    }

    private static List<RemoteFile> distinct(List<RemoteFile> files) {
        return files.stream().collect(Collectors.toMap(RemoteFile::path, file -> file, (first, second) -> first, LinkedHashMap::new))
            .values().stream().toList();
    }

    private static JsonObject parse(byte[] json) {
        return JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    static String sha1(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
