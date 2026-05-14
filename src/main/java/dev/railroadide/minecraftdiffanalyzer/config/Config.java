package dev.railroadide.minecraftdiffanalyzer.config;

import lombok.Data;

import java.nio.file.Path;

@Data
public final class Config {
    private static final Config INSTANCE = new Config();

    public static Config getInstance() {
        return INSTANCE;
    }

    private Config() {
    }

    private Path CLICacheDirectory = OperatingSystem.getConfigDirectory().resolve("cli-cache");
    private String userAgent = "MinecraftDiffAnalyzer/1.0 (Railroad-Team)";
    private boolean downloadSlimIfAvailable = false;
    private String vineflowerRepoOwner = "Vineflower";
    private String vineflowerRepoName = "vineflower";
    private String vineflowerVersion = "1.12.0";
}
