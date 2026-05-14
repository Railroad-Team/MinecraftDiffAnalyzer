package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import com.google.gson.JsonElement;
import org.jspecify.annotations.Nullable;

import java.util.List;

public record Arguments(
        @Nullable List<JsonElement> game,
        @Nullable List<JsonElement> jvm
) {
}
