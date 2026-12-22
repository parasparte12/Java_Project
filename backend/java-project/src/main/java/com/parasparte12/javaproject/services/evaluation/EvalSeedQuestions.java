package com.parasparte12.javaproject.services.evaluation;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Eight default evaluation questions that fit most repositories. Plain Java, no Spring.
 *
 * <p>The expected files are picked from the repository's own indexed paths with simple name rules,
 * preferring files near the root. A question with no matching file is skipped, so a seed never
 * points at a file that does not exist.
 */
public final class EvalSeedQuestions {

    /** A default question with the files it should find. */
    public record Seed(String question, List<String> expectedPaths) {
    }

    private record Rule(String question, Predicate<String> matches) {
    }

    private static final int MAX_PATHS = 5;

    private static final Set<String> ENTRY_POINT_FILES = Set.of(
            "main.java", "main.kt", "main.py", "__main__.py", "app.py", "manage.py", "main.go", "main.rs",
            "program.cs", "server.js", "server.ts", "app.js", "app.ts", "main.js", "main.jsx", "main.ts", "main.tsx");

    private static final Set<String> BUILD_FILES = Set.of(
            "pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts",
            "package.json", "requirements.txt", "pyproject.toml", "setup.py", "go.mod", "cargo.toml",
            "composer.json", "makefile");

    private static final Set<String> TEST_FOLDERS = Set.of("test", "tests", "__tests__", "spec");

    private static final Set<String> MODEL_FOLDERS = Set.of(
            "entity", "entities", "model", "models", "domain", "schema", "migrations");

    private static final List<Rule> RULES = List.of(
            new Rule("What is the purpose of this project?",
                    path -> fileName(path).startsWith("readme")),
            new Rule("Where is the application entry point and how does it start?",
                    EvalSeedQuestions::isEntryPoint),
            new Rule("Which build tool and dependencies does this project use?",
                    path -> BUILD_FILES.contains(fileName(path))),
            new Rule("How does authentication or login work?",
                    path -> containsAny(path, "auth", "login", "oauth", "security", "jwt")),
            new Rule("Where is the application configured and which settings exist?",
                    EvalSeedQuestions::isConfig),
            new Rule("Where are the tests and how are they run?",
                    EvalSeedQuestions::isTest),
            new Rule("What does the main data model look like?",
                    EvalSeedQuestions::isDataModel),
            new Rule("How are the API endpoints or routes defined?",
                    path -> containsAny(path, "controller", "route", "endpoint") || hasFolder(path, Set.of("api"))));

    private EvalSeedQuestions() {
    }

    /** How many default questions exist (some may be skipped for a given repository). */
    public static int questionCount() {
        return RULES.size();
    }

    public static List<Seed> build(Collection<String> indexedPaths) {
        return RULES.stream()
                .map(rule -> new Seed(rule.question(), indexedPaths.stream()
                        .filter(rule.matches())
                        .sorted(NEAR_ROOT_FIRST)
                        .limit(MAX_PATHS)
                        .toList()))
                .filter(seed -> !seed.expectedPaths().isEmpty())
                .toList();
    }

    /** Fewer folders first, then shorter paths, then alphabetical. */
    private static final Comparator<String> NEAR_ROOT_FIRST = Comparator
            .comparingLong((String path) -> path.chars().filter(c -> c == '/').count())
            .thenComparingInt(String::length)
            .thenComparing(Comparator.naturalOrder());

    private static boolean isEntryPoint(String path) {
        String name = fileName(path);
        return ENTRY_POINT_FILES.contains(name) || name.endsWith("application.java") || name.endsWith("application.kt");
    }

    private static boolean isConfig(String path) {
        String name = fileName(path);
        return (name.startsWith("application") && (name.endsWith(".properties") || name.endsWith(".yml")
                        || name.endsWith(".yaml")))
                || name.startsWith("config.") || name.startsWith("settings.") || name.contains(".config.")
                || name.startsWith("docker-compose")
                || hasFolder(path, Set.of("config", "configuration"));
    }

    private static boolean isTest(String path) {
        String name = fileName(path);
        return hasFolder(path, TEST_FOLDERS)
                || name.endsWith("test.java") || name.endsWith("tests.java") || name.endsWith("test.kt")
                || name.startsWith("test_") || name.endsWith("_test.py") || name.endsWith("_test.go")
                || name.contains(".test.") || name.contains(".spec.");
    }

    private static boolean isDataModel(String path) {
        return hasFolder(path, MODEL_FOLDERS) || fileName(path).endsWith(".sql") || fileName(path).equals("models.py");
    }

    private static String fileName(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.substring(lower.lastIndexOf('/') + 1);
    }

    private static boolean containsAny(String path, String... words) {
        String lower = path.toLowerCase(Locale.ROOT);
        return Arrays.stream(words).anyMatch(lower::contains);
    }

    /** True if one of the folders (not the file name) in the path is in {@code folders}. */
    private static boolean hasFolder(String path, Set<String> folders) {
        String[] parts = path.toLowerCase(Locale.ROOT).split("/");
        return Arrays.stream(parts, 0, Math.max(0, parts.length - 1)).anyMatch(folders::contains);
    }
}
