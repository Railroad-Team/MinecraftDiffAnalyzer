package dev.railroadide.minecraftdiffanalyzer.model;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.PistonMeta;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

public record VersionManifest(Latest latest, List<Version> versions) {
    private static final URI VERSION_MANIFEST_URI = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final Gson GSON = new Gson();

    public static VersionManifest fetch() throws IOException, InterruptedException {
        return fetchJson(VERSION_MANIFEST_URI, VersionManifest.class, "version manifest");
    }

    public @Nullable PistonMeta findPistonMeta(String id) throws IOException, InterruptedException {
        Version version = findVersion(id);
        return version != null ? version.fetchPistonMeta() : null;
    }

    private static <T> T fetchJson(URI uri, Class<T> type, String description) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300)
            throw new IOException("Failed to fetch " + description + " (HTTP " + response.statusCode() + ")");

        try {
            T parsed = GSON.fromJson(response.body(), type);
            if (parsed == null)
                throw new IOException(description + " response was empty");

            return parsed;
        } catch (JsonParseException exception) {
            throw new IOException("Failed to parse " + description, exception);
        }
    }

    public @Nullable Version findVersion(String id) {
        return this.versions.stream()
                .filter(version -> version.id().equals(id))
                .findFirst()
                .orElse(null);
    }

    public record Latest(String release, String snapshot) {
    }

    public record Version(
            String id,
            String type,
            String url,
            String time,
            String releaseTime,
            String sha1,
            @Nullable Integer complianceLevel
    ) {
        public PistonMeta fetchPistonMeta() throws IOException, InterruptedException {
            return fetchJson(URI.create(this.url), PistonMeta.class, "piston meta for version " + this.id);
        }
    }
}
