package dev.railroadide.minecraftdiffanalyzer;

import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.Patch;
import dev.railroadide.minecraftdiffanalyzer.config.Config;
import dev.railroadide.minecraftdiffanalyzer.decompiler.Decompiler;
import dev.railroadide.minecraftdiffanalyzer.decompiler.impl.VineflowerDecompiler;
import dev.railroadide.minecraftdiffanalyzer.decompiler.impl.VineflowerDecompilerOptions;
import dev.railroadide.minecraftdiffanalyzer.mappings.ParchmentMappings;
import dev.railroadide.minecraftdiffanalyzer.model.VersionManifest;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.Download;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.PistonMeta;
import dev.railroadide.minecraftdiffanalyzer.util.FileUtils;
import dev.railroadide.minecraftdiffanalyzer.util.SyntheticVariableRenamer;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.tree.MappingTreeView;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.IMappingProvider;
import net.fabricmc.tinyremapper.OutputConsumerPath;
import net.fabricmc.tinyremapper.TinyRemapper;
import net.fabricmc.tinyremapper.TinyUtils;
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
import java.util.regex.Pattern;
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
    private static final Pattern SYNTHETIC_LOCAL_NAME_PATTERN = Pattern.compile("^(?:\\$\\$\\d+|arg\\d+|lv\\d+|p_[A-Za-z0-9_]+_?)$");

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

    @CommandLine.Option(names = {"--rename-synthetic-variables"}, description = "Rename decompiler-generated $$ variables to type-based names in the decompiled Java output")
    private boolean renameSyntheticVariables;

    @CommandLine.Option(names = {"--parchment"}, description = "Automatically apply the latest available Parchment parameter mappings on top of official Mojang mappings")
    private boolean parchment;

    @CommandLine.Option(names = {"--remap"}, description = "Enable JAR remapping using tiny-remapper")
    private boolean remap;

    @CommandLine.Option(names = {"--mappings1"}, description = "Path to custom mapping file for the first version")
    private Path mappings1;

    @CommandLine.Option(names = {"--mappings1-from"}, description = "Source namespace for the first custom mapping file")
    private String mappings1From;

    @CommandLine.Option(names = {"--mappings1-to"}, description = "Target namespace for the first custom mapping file")
    private String mappings1To;

    @CommandLine.Option(names = {"--mappings2"}, description = "Path to custom mapping file for the second version")
    private Path mappings2;

    @CommandLine.Option(names = {"--mappings2-from"}, description = "Source namespace for the second custom mapping file")
    private String mappings2From;

    @CommandLine.Option(names = {"--mappings2-to"}, description = "Target namespace for the second custom mapping file")
    private String mappings2To;

    @Override
    public Integer call() throws Exception {
        LOGGER.info("Starting Minecraft Diff Analyzer...");
        validateOptions();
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
        PreparedVersion version1 = prepareVersion(source1, 1);
        LOGGER.info("Preparing second version...");
        PreparedVersion version2 = prepareVersion(source2, 2);
        if (version1 == null || version2 == null) {
            LOGGER.error("Failed to prepare versions for comparison.");
            return 1;
        }

        LOGGER.info("Decompiling versions...");
        Path decompiledVersion1 = decompileVersion(version1);
        Path decompiledVersion2 = decompileVersion(version2);

        if (decompiledVersion1 == null || decompiledVersion2 == null) {
            LOGGER.error("Failed to decompile versions for comparison.");
            return 1;
        }

        if (outputFile == null) {
            String name1 = version1.directory().getFileName().toString();
            String name2 = version2.directory().getFileName().toString();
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

    private void validateOptions() {
        boolean hasMappingsConfig = mappings1 != null || mappings2 != null
                || mappings1From != null || mappings1To != null
                || mappings2From != null || mappings2To != null;
        if (hasMappingsConfig && !remap)
            throw new CommandLine.ParameterException(spec.commandLine(), "Mapping options require --remap.");

        if (mappings1 == null && (mappings1From != null || mappings1To != null))
            throw new CommandLine.ParameterException(spec.commandLine(), "--mappings1-from/--mappings1-to require --mappings1.");

        if (mappings2 == null && (mappings2From != null || mappings2To != null))
            throw new CommandLine.ParameterException(spec.commandLine(), "--mappings2-from/--mappings2-to require --mappings2.");

        if (parchment && !remap)
            throw new CommandLine.ParameterException(spec.commandLine(), "--parchment requires --remap.");
    }

    private Path decompileVersion(PreparedVersion version) {
        Path inputDirectory = remap ? remapJars(version) : version.directory().resolve("jars");
        Path outputDirectory = version.directory().resolve("decompiled");
        try {
            if (inputDirectory == null)
                return null;

            Files.createDirectories(outputDirectory);

            VineflowerDecompilerOptions options = createDecompilerOptions(inputDirectory, outputDirectory);

            Decompiler<VineflowerDecompilerOptions> decompiler = new VineflowerDecompiler();

            LOGGER.info("Decompiling {} to {}...", inputDirectory, outputDirectory);
            decompiler.decompile(options).join();
            if (renameSyntheticVariables) {
                LOGGER.info("Renaming synthetic variables in {}...", outputDirectory);
                SyntheticVariableRenamer.renameInDirectory(outputDirectory);
            }
            LOGGER.info("Successfully decompiled {}.", inputDirectory);

            return outputDirectory;
        } catch (Exception exception) {
            LOGGER.error("Error decompiling version {}", version.directory(), exception);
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

    private PreparedVersion prepareVersion(InputSource source, int inputIndex) throws IOException, InterruptedException {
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

            MappingConfig mappingConfig = resolveCustomMapping(inputIndex, "provided jar", targetJar);
            if (remap && mappingConfig == null)
                throw new CommandLine.ParameterException(spec.commandLine(),
                        "Input " + inputIndex + " uses --jar" + inputIndex + ", so a custom mapping file is required when --remap is enabled.");

            if (parchment)
                throw new CommandLine.ParameterException(spec.commandLine(),
                        "--parchment requires version-based inputs because Parchment versions are discovered from Minecraft version metadata.");

            return new PreparedVersion(versionDirectory, List.of(new PreparedJar(targetJar, mappingConfig)));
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

            MappingConfig customMapping = resolveCustomMapping(inputIndex, "version " + version, null);
            MappingConfig clientMapping = resolveVersionJarMapping(versionDirectory, version, "client", inputIndex, customMapping, pistonMeta.downloads().getClientMappings());
            MappingConfig serverMapping = resolveVersionJarMapping(versionDirectory, version, "server", inputIndex, customMapping, pistonMeta.downloads().getServerMappings());

            return new PreparedVersion(versionDirectory, List.of(
                    new PreparedJar(clientJar, clientMapping),
                    new PreparedJar(serverJar, serverMapping)
            ));
        } else {
            LOGGER.error("Invalid input for the source.");
            return null;
        }
    }

    private MappingConfig resolveVersionJarMapping(Path versionDirectory, String version, String jarRole, int inputIndex,
                                                   MappingConfig customMapping, Download officialMappingsDownload) throws IOException, InterruptedException {
        if (!remap)
            return null;

        if (customMapping != null)
            return customMapping;

        if (officialMappingsDownload == null)
            return null;

        Path mappingsDirectory = versionDirectory.resolve("mappings");
        Files.createDirectories(mappingsDirectory);
        Path downloadedMappings = officialMappingsDownload.downloadSync(mappingsDirectory.resolve(jarRole + "-official.txt"));
        MappingConfig officialMapping = createOfficialMappingConfig(downloadedMappings, "official " + jarRole + " mappings for " + version);
        if (!parchment) {
            return officialMapping;
        }

        String parchmentVersion = ParchmentMappings.findLatestReleaseVersion(version);
        if (parchmentVersion == null) {
            LOGGER.warn("No Parchment release is available for Minecraft {}, using official mappings only.", version);
            return officialMapping;
        }

        Path parchmentDirectory = versionDirectory.resolve("parchment");
        Files.createDirectories(parchmentDirectory);
        Path parchmentZip = ParchmentMappings.download(version, parchmentVersion, parchmentDirectory.resolve("parchment-" + version + "-" + parchmentVersion + ".zip"));
        return createOfficialWithParchmentMappingConfig(downloadedMappings, parchmentZip,
                "official " + jarRole + " mappings with Parchment " + parchmentVersion + " for " + version);
    }

    private MappingConfig resolveCustomMapping(int inputIndex, String sourceDescription, Path jarPath) throws IOException {
        Path mappingPath = inputIndex == 1 ? mappings1 : mappings2;
        String fromNamespace = inputIndex == 1 ? mappings1From : mappings2From;
        String toNamespace = inputIndex == 1 ? mappings1To : mappings2To;
        if (mappingPath == null)
            return null;

        Path normalizedPath = mappingPath.toAbsolutePath().normalize();
        if (!Files.isRegularFile(normalizedPath))
            throw new CommandLine.ParameterException(spec.commandLine(), "Mapping file does not exist: " + normalizedPath);

        MappingFormat format;
        try {
            format = MappingReader.detectFormat(normalizedPath);
        } catch (IOException exception) {
            throw new CommandLine.ParameterException(spec.commandLine(),
                    "Failed to detect mapping format for " + normalizedPath + ": " + exception.getMessage(), exception);
        }

        if (format == null)
            throw new CommandLine.ParameterException(spec.commandLine(), "Unsupported mapping format: " + normalizedPath);

        if (format == MappingFormat.PROGUARD_FILE) {
            String resolvedFrom = fromNamespace != null ? fromNamespace : "target";
            String resolvedTo = toNamespace != null ? toNamespace : "source";
            return new MappingConfig(normalizedPath, resolvedFrom, resolvedTo,
                    "custom ProGuard mappings for " + sourceDescription + (jarPath != null ? " (" + jarPath.getFileName() + ")" : ""), null);
        }

        MemoryMappingTree mappingTree = loadMappingTree(normalizedPath);
        String resolvedFrom = fromNamespace != null ? fromNamespace : inferDefaultFromNamespace(mappingTree);
        String resolvedTo = toNamespace != null ? toNamespace : inferDefaultToNamespace(mappingTree, resolvedFrom);
        return new MappingConfig(normalizedPath, resolvedFrom, resolvedTo,
                "custom mappings for " + sourceDescription + (jarPath != null ? " (" + jarPath.getFileName() + ")" : ""), null);
    }

    private static MappingConfig createOfficialMappingConfig(Path mappingPath, String description) {
        return new MappingConfig(mappingPath, "target", "source", description, null);
    }

    private static MappingConfig createOfficialWithParchmentMappingConfig(Path officialMappingPath, Path parchmentPath, String description) {
        return new MappingConfig(officialMappingPath, "target", "source", description, parchmentPath);
    }

    private Path remapJars(PreparedVersion version) {
        Path remappedDirectory = version.directory().resolve("remapped-jars");
        try {
            deleteDirectory(remappedDirectory);
            Files.createDirectories(remappedDirectory);

            for (PreparedJar jar : version.jars()) {
                MappingConfig mapping = jar.mapping();
                if (mapping == null) {
                    LOGGER.info("Skipping remap for {} because no mappings are needed.", jar.jar().getFileName());
                    Files.copy(jar.jar(), remappedDirectory.resolve(jar.jar().getFileName()));
                    continue;
                }

                Path remappedJar = remappedDirectory.resolve(jar.jar().getFileName());
                LOGGER.info("Remapping {} using {} ({} -> {})...",
                        jar.jar().getFileName(), mapping.description(), mapping.fromNamespace(), mapping.toNamespace());
                remapJar(jar.jar(), remappedJar, mapping);
            }

            return remappedDirectory;
        } catch (Exception exception) {
            LOGGER.error("Failed to remap jars for {}", version.directory(), exception);
            return null;
        }
    }

    private void remapJar(Path inputJar, Path outputJar, MappingConfig mapping) throws IOException {
        IMappingProvider provider = createMappingProvider(mapping);
        TinyRemapper remapper = TinyRemapper.newRemapper()
                .withMappings(provider)
                .rebuildSourceFilenames(true)
                .renameInvalidLocals(true)
                .invalidLvNamePattern(SYNTHETIC_LOCAL_NAME_PATTERN)
                .inferNameFromSameLvIndex(true)
                .build();

        try (OutputConsumerPath outputConsumer = new OutputConsumerPath.Builder(outputJar).build()) {
            outputConsumer.addNonClassFiles(inputJar);
            remapper.readInputs(inputJar);
            remapper.apply(outputConsumer);
        } finally {
            remapper.finish();
        }
    }

    private IMappingProvider createMappingProvider(MappingConfig mapping) throws IOException {
        MemoryMappingTree mappingTree = loadMappingTree(mapping.path());
        IMappingProvider baseProvider = TinyUtils.createMappingProvider(mappingTree, mapping.fromNamespace(), mapping.toNamespace());
        if (mapping.parchmentPath() == null) {
            return baseProvider;
        }

        int targetNamespace = mappingTree.getDstNamespaces().indexOf(mapping.fromNamespace());
        if (targetNamespace < 0)
            throw new IOException("Namespace '" + mapping.fromNamespace() + "' was not found in " + mapping.path());

        IMappingProvider parchmentProvider = ParchmentMappings.createParameterMappingProvider(mapping.parchmentPath(), mappingTree, targetNamespace);
        return out -> {
            baseProvider.load(out);
            parchmentProvider.load(out);
        };
    }

    private MemoryMappingTree loadMappingTree(Path mappingPath) throws IOException {
        MemoryMappingTree mappingTree = new MemoryMappingTree();
        MappingReader.read(mappingPath, mappingTree);
        return mappingTree;
    }

    private String inferDefaultFromNamespace(MemoryMappingTree mappingTree) {
        String srcNamespace = mappingTree.getSrcNamespace();
        List<String> dstNamespaces = mappingTree.getDstNamespaces();
        if (dstNamespaces.contains("named")) {
            if ("official".equals(srcNamespace) || "intermediary".equals(srcNamespace))
                return srcNamespace;

            if (dstNamespaces.size() == 1)
                return srcNamespace;
        }

        throw new CommandLine.ParameterException(spec.commandLine(),
                "Unable to infer the source namespace for the custom mapping file. Supply --mappings1-from/--mappings1-to or --mappings2-from/--mappings2-to.");
    }

    private String inferDefaultToNamespace(MemoryMappingTree mappingTree, String fromNamespace) {
        List<String> dstNamespaces = mappingTree.getDstNamespaces();
        if (!fromNamespace.equals("named") && dstNamespaces.contains("named"))
            return "named";

        if (dstNamespaces.size() == 1)
            return dstNamespaces.getFirst();

        throw new CommandLine.ParameterException(spec.commandLine(),
                "Unable to infer the target namespace for the custom mapping file. Supply --mappings1-from/--mappings1-to or --mappings2-from/--mappings2-to.");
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

    record PreparedVersion(Path directory, List<PreparedJar> jars) {
    }

    record PreparedJar(Path jar, MappingConfig mapping) {
    }

    record MappingConfig(Path path, String fromNamespace, String toNamespace, String description, Path parchmentPath) {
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
