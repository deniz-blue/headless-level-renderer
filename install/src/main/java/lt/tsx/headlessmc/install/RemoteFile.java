package lt.tsx.headlessmc.install;

import java.net.URI;
import java.nio.file.Path;

public record RemoteFile(URI uri, String sha1, long size, Path path) {
}
