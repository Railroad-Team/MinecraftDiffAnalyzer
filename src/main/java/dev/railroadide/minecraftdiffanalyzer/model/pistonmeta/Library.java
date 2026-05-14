package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

public record Library(
        String name,
        @Nullable LibraryDownloads downloads,
        @Nullable List<Rule> rules,
        @Nullable Map<String, String> natives,
        @Nullable Extract extract
) {
}
