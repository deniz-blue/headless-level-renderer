package lt.tsx.headlessmc.install;

import java.util.Locale;

public enum OperatingSystem {
    LINUX("linux"), OSX("osx"), WINDOWS("windows");

    private final String manifestName;

    OperatingSystem(String manifestName) {
        this.manifestName = manifestName;
    }

    public String manifestName() {
        return manifestName;
    }

    public static OperatingSystem current() {
        String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (name.contains("win")) return WINDOWS;
        if (name.contains("mac")) return OSX;
        return LINUX;
    }
}
