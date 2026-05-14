package dev.railroadide.minecraftdiffanalyzer.decompiler.impl;

import dev.railroadide.minecraftdiffanalyzer.config.Config;
import dev.railroadide.minecraftdiffanalyzer.decompiler.DecompilerOptions;
import dev.railroadide.minecraftdiffanalyzer.github.GithubApi;
import dev.railroadide.minecraftdiffanalyzer.github.GithubRelease;
import dev.railroadide.minecraftdiffanalyzer.model.pistonmeta.Download;
import lombok.Data;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

// https://vineflower.org/usage/
@Data
public class VineflowerDecompilerOptions implements DecompilerOptions {
    private VineflowerVersionSettings vineflowerVersionSettings;
    private Path inputDirectory;
    private Path outputDirectory;
    private Path configFile;
    private final List<Path> externalLibraries = new ArrayList<>();
    private boolean file;
    private boolean folder;
    private boolean legacySaving;
    private String onlyStartsWithPrefix;
    private boolean encodeNonAsciiCharacters;
    private String banner;
    private boolean representIntAsBoolean = true;
    private boolean mapBytecodeToSource;
    private boolean decompileAssertions = true;
    private boolean decompileComplexConstantDynamics;
    private boolean decompileEnums = true;
    private boolean decompileFinally = true;
    private boolean decompileGenerics = true;
    private boolean decompileInnerClasses = true;
    private boolean decompileJava4 = true;
    private boolean decompilePreviewFeatures = true;
    private boolean decompileSwitchExpressions = true;
    private boolean addDecompilerComments = true;
    private boolean dumpBytecodeOnError = true;
    private boolean dumpCodeLines;
    private boolean dumpExceptionOnError = true;
    private boolean dumpTextTokens;
    private boolean ensureSynchronizedMonitors = true;
    private String errorMessage = "Please report this to the Vineflower issue tracker, at https://github.com/Vineflower/vineflower/issues with a copy of the class file (if you have the rights to distribute it!)";
    private String excludedClasses;
    private boolean explicitGenerics;
    private boolean forceJsrInline;
    private boolean hideDefaultConstructor = true;
    private boolean hideEmptySuper = true;
    private boolean ignoreInvalidBytecode;
    private boolean includeClasspath;
    private String includeRuntime;
    private boolean incorporateReturns = true;
    private String indentString = "   ";
    private boolean inlineSimpleLambdas = true;
    private boolean keepLiterals;
    private boolean lambdaToAnonymousClass;
    private String logLevel = "INFO";
    private int maxTimePerMethod;
    private boolean newLineSeparator = true;
    private boolean oldTryDedup;
    private boolean overrideAnnotation = true;
    private boolean patternMatching = true;
    private int preferredLineLength = 160;
    private boolean removeBridge = true;
    private boolean removeEmptyTryCatch = true;
    private boolean removeGetclass = true;
    private boolean removeImports;
    private boolean removeSynthetic = true;
    private boolean renameMembers;
    private boolean showHiddenStatements;
    private boolean simplifyStack = true;
    private boolean skipExtraFiles;
    private boolean sourcefileComments;
    private boolean syntheticNotSet;
    private boolean ternaryConstantSimplification;
    private boolean ternaryInIf = true;
    private int threadCount = 4;
    private boolean tryLoopFix = true;
    private boolean undefinedAsObject = true;
    private boolean useLvtNames = true;
    private boolean useMethodParameters = true;
    private String userRenamerClass;
    private String validateInnerClassesNames = "1";
    private boolean verifyAnonymousClasses;
    private boolean verifyMerges;
    private boolean warnInconsistentInnerAttributes = true;

    public void addExternalLibraries(Path... libraryPaths) {
        Collections.addAll(externalLibraries, libraryPaths);
    }

    @Override
    public String[] toCliArgs() {
        List<String> args = new ArrayList<>(List.of(DecompilerOptions.super.toCliArgs()));

        addStringArg(args, "cfg", pathToString(configFile));
        for (Path externalLibrary : externalLibraries) {
            addStringArg(args, "add-external", pathToString(externalLibrary));
        }

        addFlagArg(args, "file", file);
        addFlagArg(args, "folder", folder);
        addFlagArg(args, "legacy-saving", legacySaving);

        addStringArg(args, "only", onlyStartsWithPrefix);

        addBoolArg(args, "ascii-strings", encodeNonAsciiCharacters);
        addStringArg(args, "banner", banner);
        addBoolArg(args, "boolean-as-int", representIntAsBoolean);
        addBoolArg(args, "bytecode-source-mapping", mapBytecodeToSource);
        addBoolArg(args, "decompile-assert", decompileAssertions);
        addBoolArg(args, "decompile-complex-constant-dynamic", decompileComplexConstantDynamics);
        addBoolArg(args, "decompile-enums", decompileEnums);
        addBoolArg(args, "decompile-finally", decompileFinally);
        addBoolArg(args, "decompile-generics", decompileGenerics);
        addBoolArg(args, "decompile-inner", decompileInnerClasses);
        addBoolArg(args, "decompile-java4", decompileJava4);
        addBoolArg(args, "decompile-preview", decompilePreviewFeatures);
        addBoolArg(args, "decompile-switch-expressions", decompileSwitchExpressions);
        addBoolArg(args, "decompiler-comments", addDecompilerComments);
        addBoolArg(args, "dump-bytecode-on-error", dumpBytecodeOnError);
        addBoolArg(args, "dump-code-lines", dumpCodeLines);
        addBoolArg(args, "dump-exception-on-error", dumpExceptionOnError);
        addBoolArg(args, "dump-text-tokens", dumpTextTokens);
        addBoolArg(args, "ensure-synchronized-monitors", ensureSynchronizedMonitors);
        addStringArg(args, "error-message", errorMessage);
        addStringArg(args, "excluded-classes", excludedClasses);
        addBoolArg(args, "explicit-generics", explicitGenerics);
        addBoolArg(args, "force-jsr-inline", forceJsrInline);
        addBoolArg(args, "hide-default-constructor", hideDefaultConstructor);
        addBoolArg(args, "hide-empty-super", hideEmptySuper);
        addBoolArg(args, "ignore-invalid-bytecode", ignoreInvalidBytecode);
        addBoolArg(args, "include-classpath", includeClasspath);
        addStringArg(args, "include-runtime", includeRuntime);
        addBoolArg(args, "incorporate-returns", incorporateReturns);
        addStringArg(args, "indent-string", indentString);
        addBoolArg(args, "inline-simple-lambdas", inlineSimpleLambdas);
        addBoolArg(args, "keep-literals", keepLiterals);
        addBoolArg(args, "lambda-to-anonymous-class", lambdaToAnonymousClass);
        addStringArg(args, "log-level", logLevel);
        addIntArg(args, "max-time-per-method", maxTimePerMethod);
        addBoolArg(args, "new-line-separator", newLineSeparator);
        addBoolArg(args, "old-try-dedup", oldTryDedup);
        addBoolArg(args, "override-annotation", overrideAnnotation);
        addBoolArg(args, "pattern-matching", patternMatching);
        addIntArg(args, "preferred-line-length", preferredLineLength);
        addBoolArg(args, "remove-bridge", removeBridge);
        addBoolArg(args, "remove-empty-try-catch", removeEmptyTryCatch);
        addBoolArg(args, "remove-getclass", removeGetclass);
        addBoolArg(args, "remove-imports", removeImports);
        addBoolArg(args, "remove-synthetic", removeSynthetic);
        addBoolArg(args, "rename-members", renameMembers);
        addBoolArg(args, "show-hidden-statements", showHiddenStatements);
        addBoolArg(args, "simplify-stack", simplifyStack);
        addBoolArg(args, "skip-extra-files", skipExtraFiles);
        addBoolArg(args, "sourcefile-comments", sourcefileComments);
        addBoolArg(args, "synthetic-not-set", syntheticNotSet);
        addBoolArg(args, "ternary-constant-simplification", ternaryConstantSimplification);
        addBoolArg(args, "ternary-in-if", ternaryInIf);
        addIntArg(args, "thread-count", threadCount);
        addBoolArg(args, "try-loop-fix", tryLoopFix);
        addBoolArg(args, "undefined-as-object", undefinedAsObject);
        addBoolArg(args, "use-lvt-names", useLvtNames);
        addBoolArg(args, "use-method-parameters", useMethodParameters);
        addStringArg(args, "user-renamer-class", userRenamerClass);
        addStringArg(args, "validate-inner-classes-names", validateInnerClassesNames);
        addBoolArg(args, "verify-anonymous-classes", verifyAnonymousClasses);
        addBoolArg(args, "verify-merges", verifyMerges);
        addBoolArg(args, "warn-inconsistent-inner-attributes", warnInconsistentInnerAttributes);

        return args.toArray(String[]::new);
    }

    private static void addFlagArg(List<String> args, String name, boolean enabled) {
        if (enabled) {
            args.add("--" + name);
        }
    }

    private static void addBoolArg(List<String> args, String name, boolean value) {
        args.add("--" + name + "=" + (value ? "1" : "0"));
    }

    private static void addIntArg(List<String> args, String name, int value) {
        args.add("--" + name + "=" + value);
    }

    private static void addStringArg(List<String> args, String name, String value) {
        if (value == null || value.isBlank()) {
            return;
        }

        args.add("--" + name + "=" + value);
    }

    private static String pathToString(Path path) {
        return Objects.toString(path, null);
    }

    @Data
    public static class VineflowerVersionSettings {
        private Path vineflowerJar;
        private String vineflowerVersion;
        private Path vineflowerCLICacheDirectory = Config.getInstance().getCLICacheDirectory().resolve("vineflower");

        public Download createVineflowerDownload() {
            if (vineflowerVersion == null)
                throw new IllegalStateException("Vineflower version is not specified");

            GithubRelease release = GithubApi.getReleaseByTagName(Config.getInstance().getVineflowerRepoOwner(), Config.getInstance().getVineflowerRepoName(), vineflowerVersion);

            GithubRelease.ReleaseAsset jarAsset = null;
            if (Config.getInstance().isDownloadSlimIfAvailable()) {
                jarAsset = release.assets.stream()
                        .filter(asset -> asset.name.endsWith(vineflowerVersion + "-slim.jar"))
                        .findFirst()
                        .orElse(null);
            }

            if (jarAsset == null) {
                jarAsset = release.assets.stream()
                        .filter(asset -> asset.name.endsWith(vineflowerVersion + ".jar"))
                        .findFirst()
                        .orElse(null);
            }

            if (jarAsset == null)
                throw new IllegalStateException("Vineflower version " + vineflowerVersion + " does not have a compatible jar asset in the release");

            String downloadUrl = jarAsset.browserDownloadUrl;
            String algorithm = jarAsset.digest != null ? jarAsset.digest.split(":")[0] : null;
            String hash = jarAsset.digest != null ? jarAsset.digest.split(":")[1] : null;
            int size = jarAsset.size != null ? jarAsset.size : -1;

            if (algorithm == null || hash == null)
                throw new IllegalStateException("Vineflower version " + vineflowerVersion + " does not have a valid digest for the jar asset");

            if (size <= 0)
                throw new IllegalStateException("Vineflower version " + vineflowerVersion + " does not have a valid size for the jar asset");

            return new Download(algorithm, hash, size, downloadUrl);
        }
    }
}
