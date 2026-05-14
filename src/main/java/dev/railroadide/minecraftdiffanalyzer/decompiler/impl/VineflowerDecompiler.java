package dev.railroadide.minecraftdiffanalyzer.decompiler.impl;

import dev.railroadide.minecraftdiffanalyzer.decompiler.Decompiler;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.Download;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class VineflowerDecompiler implements Decompiler<VineflowerDecompilerOptions> {
    private static final Logger LOGGER = LoggerFactory.getLogger(VineflowerDecompiler.class);

    @Override
    public CompletableFuture<Void> decompile(VineflowerDecompilerOptions options) {
        CompletableFuture<Void> future = new CompletableFuture<>();

        VineflowerDecompilerOptions.VineflowerVersionSettings versionSettings = options.getVineflowerVersionSettings();
        if (versionSettings.getVineflowerJar() != null) {
            decompileWithCLI(options, versionSettings.getVineflowerJar(), future);
        } else if (versionSettings.getVineflowerVersion() != null) {
            decompileWithVineflowerVersion(options, versionSettings, future);
        } else {
            future.completeExceptionally(new IllegalArgumentException("Either vineflowerJar or vineflowerVersion must be specified in VineflowerVersionSettings"));
        }

        return future;
    }

    private static void decompileWithCLI(VineflowerDecompilerOptions options, Path vineflowerJar, CompletableFuture<Void> future) {
        // Add options to Vineflower CLI arguments
        String[] cliArgs = options.toCliArgs();

        List<String> command = new ArrayList<>();
        command.add("java");
        command.add("-jar");
        command.add(vineflowerJar.toString());
        command.addAll(Arrays.asList(cliArgs));

        LOGGER.info("Starting Vineflower process: {}", String.join(" ", command));
        try {
            var process = new ProcessBuilder()
                    .command(command)
                    .inheritIO()
                    .start();

            int exitCode = process.waitFor();
            if (exitCode != 0)
                future.completeExceptionally(new IOException("Process exited with code " + exitCode));

            future.complete(null);
        } catch (IOException exception) {
            future.completeExceptionally(new IOException("Failed to execute Vineflower decompilation process", exception));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            future.completeExceptionally(new InterruptedException("Vineflower decompilation process was interrupted"));
        }
    }

    private static void decompileWithVineflowerVersion(VineflowerDecompilerOptions options, VineflowerDecompilerOptions.VineflowerVersionSettings versionSettings, CompletableFuture<Void> future) {
        // Download the specified Vineflower version and add options to Vineflower CLI arguments
        String vineflowerVersion = versionSettings.getVineflowerVersion();

        Path cacheDirectory = versionSettings.getVineflowerCLICacheDirectory();
        Download vineflowerDownload = versionSettings.createVineflowerDownload();
        vineflowerDownload.download(cacheDirectory).whenComplete((path, exception) -> {
            if (exception != null) {
                future.completeExceptionally(exception);
            } else {
                decompileWithCLI(options, path, future);
            }
        });
    }
}
