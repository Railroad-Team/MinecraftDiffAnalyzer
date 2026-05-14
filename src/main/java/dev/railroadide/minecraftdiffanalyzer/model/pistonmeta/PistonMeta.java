package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import org.jspecify.annotations.Nullable;

import java.util.List;

public record PistonMeta(
        @Nullable Arguments arguments,
        @Nullable String minecraftArguments,
        @Nullable AssetIndex assetIndex,
        @Nullable String assets,
        @Nullable Integer complianceLevel,
        Downloads downloads,
        String id,
        @Nullable String inheritsFrom,
        @Nullable JavaVersion javaVersion,
        List<Library> libraries,
        @Nullable Logging logging,
        @Nullable String mainClass,
        @Nullable Integer minimumLauncherVersion,
        String releaseTime,
        String time,
        String type
) {
}
