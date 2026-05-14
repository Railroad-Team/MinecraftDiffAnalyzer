package dev.railroadide.minecraftdiffanalyzer.model.pistonmeta;

import dev.railroadide.minecraftdiffanalyzer.util.FileUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

public record Download(
        String algorithm,
        String hash,
        int size,
        String url
) {
    public Download(String sha1, int size, String url) {
        this("sha1", sha1, size, url);
    }

    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();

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
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tempDirectory = parent != null ? parent : Path.of(".").toAbsolutePath().normalize();
        Path tempFile = Files.createTempFile(tempDirectory, target.getFileName().toString(), ".part");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(this.url)).GET().build();
            HttpResponse<Path> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofFile(tempFile));
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IOException("Failed to download " + this.url + " (HTTP " + response.statusCode() + ")");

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

        String actualHash = FileUtils.hash(this.algorithm, file);
        if (!actualHash.equalsIgnoreCase(this.hash))
            throw new IOException(this.algorithm + " mismatch for " + file + ": expected " + this.hash + ", got " + actualHash);
    }
}
