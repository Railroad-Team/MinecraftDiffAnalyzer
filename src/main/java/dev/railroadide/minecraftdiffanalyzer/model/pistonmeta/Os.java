package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

public record Os(
        @Nullable String name,
        @Nullable String version,
        @Nullable String arch
) {
}
