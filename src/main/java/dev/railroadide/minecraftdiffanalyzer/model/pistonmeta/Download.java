package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import com.google.gson.annotations.SerializedName;
import dev.railroadide.minecraftdiffanalyzer.util.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

public record Download(
        String algorithm,
        @SerializedName("sha1")
        String hash,
        int size,
        String url
) {
    private static final Logger LOGGER = LoggerFactory.getLogger(Download.class);

    public Download(String hash, int size, String url) {
        this("sha1", hash, size, url);
    }

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String fileName() {
        String path = URI.create(this.url).getPath();
        int lastSlash = path.lastIndexOf('/');
        return lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
    }

    public CompletableFuture<Path> download(Path destination) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return downloadSync(destination);
            } catch (IOException | InterruptedException exception) {
                throw new RuntimeException("Failed to download " + this.url, exception);
            }
        });
    }

    public Path downloadSync(Path destination) throws IOException, InterruptedException {
        Path target = Files.isDirectory(destination) ? destination.resolve(fileName()) : destination;
        if (Files.exists(target)) {
            LOGGER.info("File already exists, verifying: {}", target);
            verify(target);
            return target;
        }

        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        LOGGER.info("Downloading {}...", this.url);
        Path tempDirectory = parent != null ? parent : Path.of(".").toAbsolutePath().normalize();
        Path tempFile = Files.createTempFile(tempDirectory, target.getFileName().toString(), ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(this.url))
                    .timeout(Duration.ofMinutes(5))
                    .GET()
                    .build();
            HttpResponse<Path> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofFile(tempFile));
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IOException("Failed to download " + this.url + " (HTTP " + response.statusCode() + ")");

            LOGGER.info("Download finished, verifying: {}", target);
            verify(tempFile);
            FileUtils.moveIntoPlace(tempFile, target);
            return target;
        } catch (IOException | InterruptedException exception) {
            Files.deleteIfExists(tempFile);
            throw exception;
        }
    }

    public void verify(Path file) throws IOException {
        if (!Files.isRegularFile(file))
            throw new IOException("Downloaded file does not exist: " + file.toAbsolutePath().normalize());

        long actualSize = Files.size(file);
        if (actualSize != this.size)
            throw new IOException("Size mismatch for " + file + ": expected " + this.size + " bytes, got " + actualSize + " bytes");

        if (this.hash != null) {
            String actualHash = FileUtils.hash(getActualAlgorithm(), file);
            if (!actualHash.equalsIgnoreCase(this.hash))
                throw new IOException(getActualAlgorithm() + " mismatch for " + file + ": expected " + this.hash + ", got " + actualHash);
        }
    }

    private String getActualAlgorithm() {
        return this.algorithm == null ? "sha1" : this.algorithm;
    }
}
