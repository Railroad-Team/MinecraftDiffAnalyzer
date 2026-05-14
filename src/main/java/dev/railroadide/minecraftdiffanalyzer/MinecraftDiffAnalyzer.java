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
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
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

    @CommandLine.Option(names = {"-o", "--output"}, description = "File to write the unified diff to. Defaults to a dynamic name based on versions.")
    private Path outputFile;

    @CommandLine.Option(names = {"--keep-decompiled"}, description = "Keep the decompiled output directories after diffing")
    private boolean keepDecompiled;

    @CommandLine.Option(names = {"-e", "--exclude-packages"}, split = ",", description = "Comma-separated list of packages to exclude (e.g. com.mojang.datafixers)")
    private List<String> excludePackages = new ArrayList<>();

    @CommandLine.Option(names = {"-w", "--ignore-whitespace"}, description = "Ignore differences in whitespace")
    private boolean ignoreWhitespace;

    @Override
    public Integer call() throws Exception {
        LOGGER.info("Starting Minecraft Diff Analyzer...");
        if (cacheDirectory != null) {
            cacheDirectory = cacheDirectory.toAbsolutePath().normalize();
        } else {
            cacheDirectory = Files.createTempDirectory("minecraft-diff-analyzer-cache");
            Runtime.getRuntime().addShutdownHook(new Thread(this::cleanupCacheDirectory, "MinecraftDiffAnalyzer Cache Cleanup Thread"));
        }

        LOGGER.info("Using cache directory: {}", cacheDirectory);
        Files.createDirectories(cacheDirectory);

        InputSource source1 = first.toSource();
        InputSource source2 = second.toSource();

        LOGGER.info("Preparing first version...");
        Path version1Directory = prepareVersion(source1);
        LOGGER.info("Preparing second version...");
        Path version2Directory = prepareVersion(source2);
        if (version1Directory == null || version2Directory == null) {
            LOGGER.error("Failed to prepare versions for comparison.");
            return 1;
        }

        LOGGER.info("Decompiling versions...");
        Path decompiledVersion1 = decompileVersion(version1Directory);
        Path decompiledVersion2 = decompileVersion(version2Directory);

        if (decompiledVersion1 == null || decompiledVersion2 == null) {
            LOGGER.error("Failed to decompile versions for comparison.");
            return 1;
        }

        if (outputFile == null) {
            String name1 = version1Directory.getFileName().toString();
            String name2 = version2Directory.getFileName().toString();
            outputFile = cacheDirectory.resolve(String.format("diff_%s_vs_%s.patch", name1, name2));
        }

        LOGGER.info("Generating diff...");
        generateDiff(decompiledVersion1, decompiledVersion2, outputFile);

        if (!keepDecompiled) {
            LOGGER.info("Cleaning up decompiled directories...");
            deleteDirectory(decompiledVersion1);
            deleteDirectory(decompiledVersion2);
        }

        LOGGER.info("Finished successfully!");
        return 0;
    }

    private void deleteDirectory(Path directory) {
        if (!Files.exists(directory))
            return;

        try (Stream<Path> stream = Files.walk(directory)) {
            stream.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException exception) {
                            LOGGER.warn("Failed to delete file during cleanup: {}", path, exception);
                        }
                    });
        } catch (IOException exception) {
            LOGGER.warn("Failed to clean up directory: {}", directory, exception);
        }
    }

    private void generateDiff(Path originalDir, Path revisedDir, Path outputFile) throws IOException {
        Set<Path> relativePaths = new HashSet<>();
        if (Files.exists(originalDir)) {
            try (Stream<Path> stream = Files.walk(originalDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".java"))
                        .map(originalDir::relativize)
                        .forEach(relativePaths::add);
            }
        }

        if (Files.exists(revisedDir)) {
            try (Stream<Path> stream = Files.walk(revisedDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> path.toString().endsWith(".java"))
                        .map(revisedDir::relativize)
                        .forEach(relativePaths::add);
            }
        }

        LOGGER.info("Comparing {} files...", relativePaths.size());
        List<String> unifiedDiff = new ArrayList<>();
        int count = 0;
        int total = relativePaths.size();
        for (Path relativePath : relativePaths) {
            count++;
            if (count % 500 == 0) {
                LOGGER.info("Compared {}/{} files...", count, total);
            }
            String pathStr = relativePath.toString().replace('\\', '/');
            String packageName = pathStr.replace('/', '.');
            if (packageName.endsWith(".java")) {
                packageName = packageName.substring(0, packageName.length() - 5);
            }

            if (excludePackages != null && excludePackages.stream().anyMatch(packageName::startsWith))
                continue;

            Path originalFile = originalDir.resolve(relativePath);
            Path revisedFile = revisedDir.resolve(relativePath);

            List<String> originalLines = Files.exists(originalFile) ? Files.readAllLines(originalFile) : List.of();
            List<String> revisedLines = Files.exists(revisedFile) ? Files.readAllLines(revisedFile) : List.of();

            BiPredicate<String, String> equalizer = ignoreWhitespace
                    ? (a, b) -> a.trim().equals(b.trim())
                    : String::equals;

            Patch<String> patch = DiffUtils.diff(originalLines, revisedLines, equalizer);
            if (!patch.getDeltas().isEmpty()) {
                List<String> fileDiff = UnifiedDiffUtils.generateUnifiedDiff(
                        "a/" + pathStr,
                        "b/" + pathStr,
                        originalLines, patch, 3);
                unifiedDiff.addAll(fileDiff);
            }
        }

        if (outputFile != null) {
            Files.write(outputFile, unifiedDiff);
            LOGGER.info("Diff written to {}", outputFile);
        }
    }

    private Path decompileVersion(Path versionDirectory) {
        Path inputDirectory = versionDirectory.resolve("jars");
        Path outputDirectory = versionDirectory.resolve("decompiled");
        try {
            Files.createDirectories(outputDirectory);

            VineflowerDecompilerOptions options = createDecompilerOptions(inputDirectory, outputDirectory);

            Decompiler<VineflowerDecompilerOptions> decompiler = new VineflowerDecompiler();

            LOGGER.info("Decompiling {} to {}...", inputDirectory, outputDirectory);
            decompiler.decompile(options).join();
            LOGGER.info("Successfully decompiled {}.", inputDirectory);

            return outputDirectory;
        } catch (Exception exception) {
            LOGGER.error("Error decompiling version {}", versionDirectory, exception);
            return null;
        }
    }

    private @NonNull VineflowerDecompilerOptions createDecompilerOptions(Path inputDirectory, Path outputDirectory) throws IOException {
        var options = new VineflowerDecompilerOptions();
        options.setInputDirectory(inputDirectory);
        options.setOutputDirectory(outputDirectory);
        options.setFolder(true); // Treat output as folder

        var versionSettings = new VineflowerDecompilerOptions.VineflowerVersionSettings();
        versionSettings.setVineflowerVersion(Config.getInstance().getVineflowerVersion());
        Path vfCache = cacheDirectory.resolve("vineflower");
        Files.createDirectories(vfCache);
        versionSettings.setVineflowerCLICacheDirectory(vfCache);
        options.setVineflowerVersionSettings(versionSettings);
        return options;
    }

    private Path prepareVersion(InputSource source) throws IOException, InterruptedException {
        Path versionDirectory;
        if (source instanceof JarSource(Path jar)) {
            LOGGER.info("Using provided jar: {}", jar);
            versionDirectory = cacheDirectory.resolve(jar.getFileName().toString().replaceAll("\\.jar$", ""));
            Path jarsDirectory = versionDirectory.resolve("jars");
            Path extractedDirectory = versionDirectory.resolve("extracted");
            Files.createDirectories(jarsDirectory);
            Files.createDirectories(extractedDirectory);

            Path targetJar = jarsDirectory.resolve(jar.getFileName());
            if (!Files.exists(targetJar)) {
                Files.copy(jar, targetJar);
            }

            if (isDirNotEmpty(extractedDirectory)) {
                LOGGER.info("Jar already extracted to {}, skipping...", extractedDirectory);
            } else {
                LOGGER.info("Extracting jar to {}...", extractedDirectory);
                FileUtils.extractZip(targetJar, extractedDirectory);
            }
        } else if (source instanceof VersionSource(String version)) {
            LOGGER.info("Preparing version {}...", version);
            versionDirectory = cacheDirectory.resolve(version);
            Path jarsDirectory = versionDirectory.resolve("jars");
            Path extractedDirectory = versionDirectory.resolve("extracted");
            Files.createDirectories(jarsDirectory);
            Files.createDirectories(extractedDirectory);

            LOGGER.info("Fetching version manifest...");
            VersionManifest manifest = VersionManifest.fetch();
            LOGGER.info("Finding meta for version {}...", version);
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

            Path clientJar = jarsDirectory.resolve("client.jar");
            Path serverJar = jarsDirectory.resolve("server.jar");
            LOGGER.info("Downloading client jar for {}...", version);
            clientJar = clientDownload.downloadSync(clientJar);
            LOGGER.info("Downloading server jar for {}...", version);
            serverJar = serverDownload.downloadSync(serverJar);

            Path clientExtracted = extractedDirectory.resolve("client");
            if (isDirNotEmpty(clientExtracted)) {
                LOGGER.info("Client jar already extracted, skipping...");
            } else {
                LOGGER.info("Extracting client jar...");
                FileUtils.extractZip(clientJar, clientExtracted);
            }

            Path serverExtracted = extractedDirectory.resolve("server");
            if (isDirNotEmpty(serverExtracted)) {
                LOGGER.info("Server jar already extracted, skipping...");
            } else {
                LOGGER.info("Extracting server jar...");
                FileUtils.extractZip(serverJar, serverExtracted);
            }
        } else {
            LOGGER.error("Invalid input for the source.");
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

    private boolean isDirNotEmpty(Path directory) throws IOException {
        if (!Files.exists(directory))
            return false;

        try (Stream<Path> stream = Files.list(directory)) {
            return stream.findAny().isPresent();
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
