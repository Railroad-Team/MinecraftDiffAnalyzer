package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

import java.util.Map;

public record LibraryDownloads(
        @Nullable Download artifact,
        @Nullable Map<String, Download> classifiers
) {
}
