package dev.railroadide.minecraftdiffanalyzer.util;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ParserConfiguration.LanguageLevel;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.CallableDeclaration;
import com.github.javaparser.ast.body.ConstructorDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.SimpleName;
import com.github.javaparser.ast.nodeTypes.NodeWithSimpleName;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.visitor.VoidVisitorAdapter;
import com.github.javaparser.printer.lexicalpreservation.LexicalPreservingPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class SyntheticVariableRenamer {
    private static final Logger LOGGER = LoggerFactory.getLogger(SyntheticVariableRenamer.class);
    private static final Pattern SYNTHETIC_NAME = Pattern.compile("\\$\\$\\d+");
    private static final Set<String> JAVA_KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile",
            "while", "true", "false", "null", "var", "record", "sealed", "permits", "yield", "when");
    private static final SyntheticRenameVisitor RENAME_VISITOR = new SyntheticRenameVisitor();
    private static final JavaParser JAVA_PARSER = new JavaParser(new ParserConfiguration()
            .setLanguageLevel(LanguageLevel.BLEEDING_EDGE));

    private SyntheticVariableRenamer() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static void renameInDirectory(Path root) throws IOException {
        if (!Files.isDirectory(root))
            return;

        int skippedFiles = 0;
        for (Path javaFile : findJavaFiles(root)) {
            if (!renameInFile(javaFile)) {
                skippedFiles++;
            }
        }

        if (skippedFiles > 0) {
            LOGGER.warn("Skipped synthetic variable renaming for {} files in {} due to parse errors.", skippedFiles, root);
        }
    }

    private static boolean renameInFile(Path path) throws IOException {
        CompilationUnit compilationUnit = parse(path);
        if (compilationUnit == null)
            return false;

        LexicalPreservingPrinter.setup(compilationUnit);

        RenameContext context = new RenameContext(compilationUnit);
        RENAME_VISITOR.visit(compilationUnit, context);
        if (context.getRenameCount() == 0)
            return true;

        Files.writeString(path, LexicalPreservingPrinter.print(compilationUnit));
        LOGGER.info("Renamed {} synthetic variables in {}", context.getRenameCount(), path);
        return true;
    }

    private static List<Path> findJavaFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .toList();
        }
    }

    private static CompilationUnit parse(Path path) throws IOException {
        String content = Files.readString(path);
        ParseResult<CompilationUnit> parseResult = JAVA_PARSER.parse(content);
        if (!parseResult.isSuccessful() || parseResult.getResult().isEmpty())
            return null;

        return parseResult.getResult().orElseThrow();
    }

    private static final class SyntheticRenameVisitor extends VoidVisitorAdapter<RenameContext> {
        @Override
        public void visit(MethodDeclaration node, RenameContext context) {
            renameWithinScope(node, context);
            super.visit(node, context);
        }

        @Override
        public void visit(ConstructorDeclaration node, RenameContext context) {
            renameWithinScope(node, context);
            super.visit(node, context);
        }

        @Override
        public void visit(CatchClause node, RenameContext context) {
            renameWithinScope(node, context);
            super.visit(node, context);
        }

        @Override
        public void visit(ForEachStmt node, RenameContext context) {
            renameWithinScope(node, context);
            super.visit(node, context);
        }

        private static void renameWithinScope(Node scope, RenameContext context) {
            Map<String, String> replacements = collectScopeReplacements(scope, context);
            if (replacements.isEmpty()) {
                return;
            }

            scope.findAll(SimpleName.class).forEach(name -> {
                String replacement = replacements.get(name.getIdentifier());
                if (replacement != null) {
                    name.setIdentifier(replacement);
                }
            });
        }

        private static Map<String, String> collectScopeReplacements(Node scope, RenameContext context) {
            Set<String> usedNames = new HashSet<>();
            scope.findAll(SimpleName.class).forEach(name -> usedNames.add(name.getIdentifier()));

            Map<String, String> replacements = new LinkedHashMap<>();
            List<VariableDeclarator> variables = new ArrayList<>(scope.findAll(VariableDeclarator.class));
            for (VariableDeclarator variable : variables) {
                register(variable, variable.getType().asString(), usedNames, replacements, context);
            }

            if (scope instanceof CallableDeclaration<?> callable) {
                callable.getParameters().forEach(parameter ->
                        register(parameter, parameter.getType().asString(), usedNames, replacements, context));
            }

            if (scope instanceof CatchClause catchClause)
                register(catchClause.getParameter(), catchClause.getParameter().getType().asString(), usedNames, replacements, context);

            if (scope instanceof ForEachStmt forEachStmt) {
                forEachStmt.getVariable().getVariables().forEach(variable ->
                        register(variable, variable.getType().asString(), usedNames, replacements, context));
            }

            return replacements;
        }

        private static void register(NodeWithSimpleName<?> node, String rawType, Set<String> usedNames,
                                     Map<String, String> replacements, RenameContext context) {
            String currentName = node.getNameAsString();
            if (!SYNTHETIC_NAME.matcher(currentName).matches() || replacements.containsKey(currentName))
                return;

            String baseName = toVariableName(rawType);
            if (baseName == null || baseName.isBlank())
                return;

            String replacement = context.uniquify(baseName, usedNames);
            replacements.put(currentName, replacement);
            context.incrementRenameCount();
        }
    }

    private static final class RenameContext {
        private final Set<String> globalIdentifiers = new HashSet<>();
        private final Map<String, Integer> baseNameCounts = new HashMap<>();
        private int renameCount;

        private RenameContext(CompilationUnit compilationUnit) {
            compilationUnit.findAll(SimpleName.class).forEach(name -> globalIdentifiers.add(name.getIdentifier()));
        }

        private String uniquify(String baseName, Set<String> scopeIdentifiers) {
            int nextIndex = baseNameCounts.merge(baseName, 1, Integer::sum);
            String candidate = nextIndex == 1 ? baseName : baseName + nextIndex;
            while (scopeIdentifiers.contains(candidate) || globalIdentifiers.contains(candidate) || JAVA_KEYWORDS.contains(candidate)) {
                nextIndex = baseNameCounts.merge(baseName, 1, Integer::sum);
                candidate = baseName + nextIndex;
            }

            scopeIdentifiers.add(candidate);
            globalIdentifiers.add(candidate);
            return candidate;
        }

        private void incrementRenameCount() {
            renameCount++;
        }

        private int getRenameCount() {
            return renameCount;
        }
    }

    private static String toVariableName(String rawType) {
        String cleanedType = rawType.trim();
        if (cleanedType.isEmpty())
            return null;

        cleanedType = cleanedType.replace("...", "").replace("[]", "");
        int genericStart = cleanedType.indexOf('<');
        if (genericStart >= 0)
            cleanedType = cleanedType.substring(0, genericStart);

        int lastDot = cleanedType.lastIndexOf('.');
        String simpleName = lastDot >= 0 ? cleanedType.substring(lastDot + 1) : cleanedType;
        if (simpleName.isEmpty())
            return null;

        return switch (simpleName) {
            case "boolean" -> "flag";
            case "byte", "short", "int", "long", "float", "double" -> simpleName + "Value";
            case "char" -> "character";
            default -> decapitalize(simpleName);
        };
    }

    private static String decapitalize(String value) {
        if (value.isEmpty())
            return value;

        if (value.length() > 1 && Character.isUpperCase(value.charAt(0)) && Character.isUpperCase(value.charAt(1)))
            return value.substring(0, 1).toLowerCase(Locale.ROOT) + value.substring(1);

        return Character.toLowerCase(value.charAt(0)) + value.substring(1);
    }
}
