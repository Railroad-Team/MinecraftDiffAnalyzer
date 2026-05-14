package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

public record Rule(
        String action,
        @Nullable Os os
) {
}
