package lt.tsx.headlessmc.install;

import java.io.IOException;
import java.net.URI;

@FunctionalInterface
public interface Downloads {
    byte[] fetch(URI uri) throws IOException;
}
