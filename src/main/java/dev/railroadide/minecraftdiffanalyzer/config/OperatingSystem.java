package dev.railroadide.minecraftdiffanalyzer.config;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Enum representing the operating system on which the application is running.
 * It provides methods to detect the current operating system and retrieve it.
 */
public enum OperatingSystem {
    WINDOWS, MAC, LINUX, UNKNOWN;

    /**
     * The current operating system detected at runtime.
     * This is a static final field that is initialised when the class is loaded.
     */
    public static final OperatingSystem CURRENT = detect();

    /**
     * Detects the operating system based on the system property "os.name".
     * It checks for known substrings to determine if the OS is Windows, Mac, Linux, or unknown.
     *
     * @return the detected OperatingSystem enum value
     */
    public static OperatingSystem detect() {
        String os = System.getProperty("os.name", "unknown").toLowerCase(Locale.ENGLISH);
        if (os.contains("win"))
            return WINDOWS;

        if (os.contains("mac"))
            return MAC;

        if (os.contains("nux")
                || os.contains("nix")
                || os.contains("aix"))
            return LINUX;

        return UNKNOWN;
    }

    public static boolean isMac() {
        return CURRENT == MAC;
    }

    public static boolean isWindows() {
        return CURRENT == WINDOWS;
    }

    public static boolean isLinux() {
        return CURRENT == LINUX;
    }

    public static Path getConfigDirectory() {
        String userHome = System.getProperty("user.home");
        switch (CURRENT) {
            case WINDOWS -> {
                String appData = System.getenv("APPDATA");
                if (appData != null && !appData.isEmpty()) {
                    return Path.of(appData, "MinecraftDiffAnalyzer");
                } else {
                    return Path.of(userHome, "AppData", "Roaming", "MinecraftDiffAnalyzer");
                }
            }
            case MAC -> {
                return Path.of(userHome, "Library", "Application Support", "MinecraftDiffAnalyzer");
            }
            case LINUX -> {
                String xdgConfigHome = System.getenv("XDG_CONFIG_HOME");
                if (xdgConfigHome != null && !xdgConfigHome.isEmpty()) {
                    return Path.of(xdgConfigHome, "MinecraftDiffAnalyzer");
                } else {
                    return Path.of(userHome, ".config", "MinecraftDiffAnalyzer");
                }
            }
            default -> throw new UnsupportedOperationException("Unsupported operating system: " + CURRENT);
        }
    }
}

