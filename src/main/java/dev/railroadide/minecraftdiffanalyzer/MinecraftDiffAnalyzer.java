package dev.railroadide.minecraftdiffanalyzer;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.Patch;
import dev.railroadide.minecraftdiffanalyzer.config.Config;
import dev.railroadide.minecraftdiffanalyzer.decompiler.Decompiler;
import dev.railroadide.minecraftdiffanalyzer.decompiler.impl.VineflowerDecompiler;
import dev.railroadide.minecraftdiffanalyzer.decompiler.impl.VineflowerDecompilerOptions;
import dev.railroadide.minecraftdiffanalyzer.model.VersionManifest;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.Download;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.PistonMeta;
import dev.railroadide.minecraftdiffanalyzer.util.FileUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import picocli.CommandLine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

@CommandLine.Command(
        name = "minecraft-diff-analyzer",
        mixinStandardHelpOptions = true,
        version = "1.0",
        description = "Analyzes differences between two Minecraft versions or two jar files."
)
public class MinecraftDiffAnalyzer implements Callable<Integer> {
    private static final Logger LOGGER = LoggerFactory.getLogger(MinecraftDiffAnalyzer.class);

    @CommandLine.Spec
    private CommandLine.Model.CommandSpec spec;

    static void main(String[] args) {
        int exitCode = new CommandLine(new MinecraftDiffAnalyzer()).execute(args);
        System.exit(exitCode);
    }

    @CommandLine.ArgGroup(multiplicity = "1")
    private FirstInput first;

    @CommandLine.ArgGroup(multiplicity = "1")
    private SecondInput second;

    @CommandLine.Option(names = {"-c", "--cache"}, description = "Directory to use for caching extracted versions")
    private Path cacheDirectory;

    @CommandLine.Option(names = {"-o", "--output"}, description = "File to write the unified diff to")
    private Path outputFile;

    @Override
    public Integer call() throws Exception {
        if (cacheDirectory != null) {
            cacheDirectory = cacheDirectory.toAbsolutePath().normalize();
        } else {
            cacheDirectory = Files.createTempDirectory("minecraft-diff-analyzer-cache");
            Runtime.getRuntime().addShutdownHook(new Thread(this::cleanupCacheDirectory, "MinecraftDiffAnalyzer Cache Cleanup Thread"));
        }

        Files.createDirectories(cacheDirectory);

        InputSource source1 = first.toSource();
        InputSource source2 = second.toSource();

        Path version1Directory = prepareVersion(source1);
        Path version2Directory = prepareVersion(source2);
        if (version1Directory == null || version2Directory == null) {
            LOGGER.error("Failed to prepare versions for comparison.");
            return 1;
        }

        Path decompiledVersion1 = decompileVersion(version1Directory);
        Path decompiledVersion2 = decompileVersion(version2Directory);

        if (decompiledVersion1 == null || decompiledVersion2 == null) {
            LOGGER.error("Failed to decompile versions for comparison.");
            return 1;
        }

        generateDiff(decompiledVersion1, decompiledVersion2, outputFile);

        return 0;
    }

    private void generateDiff(Path originalDir, Path revisedDir, Path outputFile) throws IOException {
        Set<Path> relativePaths = new HashSet<>();
        if (Files.exists(originalDir)) {
            try (Stream<Path> stream = Files.walk(originalDir)) {
                stream.filter(Files::isRegularFile)
                      .filter(p -> p.toString().endsWith(".java"))
                      .map(originalDir::relativize)
                      .forEach(relativePaths::add);
            }
        }
        if (Files.exists(revisedDir)) {
            try (Stream<Path> stream = Files.walk(revisedDir)) {
                stream.filter(Files::isRegularFile)
                      .filter(p -> p.toString().endsWith(".java"))
                      .map(revisedDir::relativize)
                      .forEach(relativePaths::add);
            }
        }

        List<String> unifiedDiff = new java.util.ArrayList<>();
        for (Path relativePath : relativePaths) {
            Path originalFile = originalDir.resolve(relativePath);
            Path revisedFile = revisedDir.resolve(relativePath);

            List<String> originalLines = Files.exists(originalFile) ? Files.readAllLines(originalFile) : List.of();
            List<String> revisedLines = Files.exists(revisedFile) ? Files.readAllLines(revisedFile) : List.of();

            Patch<String> patch = DiffUtils.diff(originalLines, revisedLines);
            if (!patch.getDeltas().isEmpty()) {
                List<String> fileDiff = UnifiedDiffUtils.generateUnifiedDiff(
                        "a/" + relativePath.toString().replace('\\', '/'),
                        "b/" + relativePath.toString().replace('\\', '/'),
                        originalLines, patch, 3);
                unifiedDiff.addAll(fileDiff);
            }
        }

        if (outputFile != null) {
            Files.write(outputFile, unifiedDiff);
            LOGGER.info("Diff written to {}", outputFile);
        } else {
            unifiedDiff.forEach(System.out::println);
        }
    }

    private Path decompileVersion(Path versionDirectory) {
        Path outputDirectory = versionDirectory.resolve("decompiled");
        try {
            Files.createDirectories(outputDirectory);

            VineflowerDecompilerOptions options = createDecompilerOptions(versionDirectory, outputDirectory);

            Decompiler<VineflowerDecompilerOptions> decompiler = new VineflowerDecompiler();
            
            LOGGER.info("Decompiling {} to {}", versionDirectory, outputDirectory);
            decompiler.decompile(options).join();
            LOGGER.info("Successfully decompiled {}", versionDirectory);
            
            return outputDirectory;
        } catch (Exception e) {
            LOGGER.error("Error decompiling version {}", versionDirectory, e);
            return null;
        }
    }

    private static @NonNull VineflowerDecompilerOptions createDecompilerOptions(Path versionDirectory, Path outputDirectory) {
        var options = new VineflowerDecompilerOptions();
        options.setInputDirectory(versionDirectory);
        options.setOutputDirectory(outputDirectory);
        options.setFolder(true); // Treat output as folder

        var versionSettings = new VineflowerDecompilerOptions.VineflowerVersionSettings();
        versionSettings.setVineflowerVersion(Config.getInstance().getVineflowerVersion());
        options.setVineflowerVersionSettings(versionSettings);
        return options;
    }

    private Path prepareVersion(InputSource source) throws IOException, InterruptedException {
        Path versionDirectory;
        if (source instanceof JarSource(Path jar)) {
            versionDirectory = cacheDirectory.resolve(jar.getFileName().toString().replaceAll("\\.jar$", ""));
            Files.createDirectories(versionDirectory);
            FileUtils.extractZip(jar, versionDirectory);
        } else if (source instanceof VersionSource(String version)) {
            versionDirectory = cacheDirectory.resolve(version);
            Files.createDirectories(versionDirectory);

            VersionManifest manifest = VersionManifest.fetch();
            PistonMeta pistonMeta = manifest.findPistonMeta(version);
            if (pistonMeta == null) {
                LOGGER.error("Version '{}' not found in version manifest.", version);
                return null;
            }

            Download clientDownload = pistonMeta.downloads().getClient();
            Download serverDownload = pistonMeta.downloads().getServer();
            if (clientDownload == null || serverDownload == null) {
                LOGGER.error("Version '{}' does not have client or server download information.", version);
                return null;
            }

            Path clientJar = versionDirectory.resolve("client.jar");
            Path serverJar = versionDirectory.resolve("server.jar");
            clientJar = clientDownload.downloadSync(clientJar);
            serverJar = serverDownload.downloadSync(serverJar);

            FileUtils.extractZip(clientJar, versionDirectory.resolve("client"));
            FileUtils.extractZip(serverJar, versionDirectory.resolve("server"));
        } else {
            LOGGER.error("Invalid input for the first source.");
            return null;
        }

        return versionDirectory;
    }

    private void cleanupCacheDirectory() {
        try (Stream<Path> stream = Files.walk(cacheDirectory)) {
            stream.filter(path -> FileUtils.isOlderThan(path, TimeUnit.DAYS.toMillis(1), true))
                    .sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException exception) {
                            LOGGER.warn("Failed to delete cache file: {}", path, exception);
                        }
                    });
        } catch (IOException exception) {
            LOGGER.warn("Failed to clean up cache directory: {}", cacheDirectory, exception);
        }
    }

    sealed interface InputSource permits VersionSource, JarSource {
    }

    record VersionSource(String version) implements InputSource {
    }

    record JarSource(Path jar) implements InputSource {
    }

    static final class FirstInput {
        @CommandLine.Option(names = "--version1")
        String version;

        @CommandLine.Option(names = "--jar1")
        Path jar;

        InputSource toSource() {
            if (jar != null)
                return new JarSource(jar.toAbsolutePath().normalize());

            return new VersionSource(version);
        }
    }

    static final class SecondInput {
        @CommandLine.Option(names = "--version2")
        String version;

        @CommandLine.Option(names = "--jar2")
        Path jar;

        InputSource toSource() {
            if (jar != null)
                return new JarSource(jar.toAbsolutePath().normalize());

            return new VersionSource(version);
        }
    }
}
