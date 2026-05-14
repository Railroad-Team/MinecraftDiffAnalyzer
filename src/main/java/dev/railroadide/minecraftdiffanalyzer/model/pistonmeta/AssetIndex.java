package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

public record AssetIndex(
        String id,
        String sha1,
        int size,
        int totalSize,
        String url
) {
}
