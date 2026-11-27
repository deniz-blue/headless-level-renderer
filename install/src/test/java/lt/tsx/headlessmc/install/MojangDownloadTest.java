package lt.tsx.headlessmc.install;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MojangDownloadTest {
    @TempDir
    Path root;

    @Test
    void resolvesTheRealPlanAndDownloadsItsSmallestFile() throws IOException {
        assumeFalse(Boolean.getBoolean("headlessmc.offline"), "offline");
        assumeTrue(resolves(Installer.MOJANG_MANIFEST.getHost()), "piston-meta.mojang.com does not resolve");
        Installer installer = Installer.mojang(root);
        InstallPlan plan = installer.plan("1.21.1");
        assertEquals("net.minecraft.client.main.Main", plan.installation().mainClass());
        assertTrue(plan.installation().classpath().getLast().endsWith(Path.of("versions", "1.21.1", "1.21.1.jar")));
        RemoteFile smallest = plan.files().stream().min(Comparator.comparingLong(RemoteFile::size)).orElseThrow();
        installer.download(List.of(smallest));
        assertEquals(smallest.size(), Files.size(smallest.path()));
    }

    private static boolean resolves(String host) {
        try {
            InetAddress.getByName(host);
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
