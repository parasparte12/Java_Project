package com.parasparte12.javaproject.services.overview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.parasparte12.javaproject.services.overview.RepoFacts.ConfigFile;
import com.parasparte12.javaproject.services.overview.RepoFacts.Folder;
import com.parasparte12.javaproject.services.overview.RepoFacts.LanguageCount;
import com.parasparte12.javaproject.services.overview.RepoFacts.Module;

/**
 * Collects {@link RepoFacts} from a repository's file list using names only: no file content and no model.
 */
public final class RepoFactsCollector {

    static final int MAX_LANGUAGES = 8;
    static final int MAX_MODULES = 12;
    static final int MAX_BUILD_FILES = 25;
    static final int MAX_TOP_LEVEL = 15;
    static final int MAX_ENTRY_POINTS = 10;

    private static final Set<String> SKIP_DIRS = Set.of(
            "node_modules", ".git", "dist", "build", "target", ".next", "vendor", "__pycache__",
            ".idea", ".vscode", "coverage", "out", ".gradle", ".mvn", "venv", ".venv");

    private static final Map<String, String> LANGUAGES = Map.ofEntries(
            Map.entry("java", "Java"), Map.entry("kt", "Kotlin"), Map.entry("kts", "Kotlin"),
            Map.entry("scala", "Scala"), Map.entry("groovy", "Groovy"),
            Map.entry("ts", "TypeScript"), Map.entry("tsx", "TypeScript"),
            Map.entry("js", "JavaScript"), Map.entry("jsx", "JavaScript"), Map.entry("mjs", "JavaScript"),
            Map.entry("cjs", "JavaScript"), Map.entry("py", "Python"), Map.entry("go", "Go"),
            Map.entry("rs", "Rust"), Map.entry("rb", "Ruby"), Map.entry("php", "PHP"), Map.entry("cs", "C#"),
            Map.entry("c", "C"), Map.entry("h", "C"), Map.entry("cpp", "C++"), Map.entry("cc", "C++"),
            Map.entry("hpp", "C++"), Map.entry("swift", "Swift"), Map.entry("dart", "Dart"),
            Map.entry("vue", "Vue"), Map.entry("svelte", "Svelte"), Map.entry("html", "HTML"),
            Map.entry("css", "CSS"), Map.entry("scss", "CSS"), Map.entry("sass", "CSS"),
            Map.entry("sql", "SQL"), Map.entry("sh", "Shell"), Map.entry("bash", "Shell"),
            Map.entry("ps1", "PowerShell"), Map.entry("md", "Markdown"));

    /** Exact file names (lower case) of build, container and config files. */
    private static final Map<String, String> BUILD_FILES = Map.ofEntries(
            Map.entry("pom.xml", "Maven build"), Map.entry("build.gradle", "Gradle build"),
            Map.entry("build.gradle.kts", "Gradle build"), Map.entry("settings.gradle", "Gradle settings"),
            Map.entry("settings.gradle.kts", "Gradle settings"), Map.entry("package.json", "npm package"),
            Map.entry("docker-compose.yml", "Docker Compose"), Map.entry("docker-compose.yaml", "Docker Compose"),
            Map.entry("compose.yml", "Docker Compose"), Map.entry("compose.yaml", "Docker Compose"),
            Map.entry("dockerfile", "Docker image"), Map.entry("requirements.txt", "Python requirements"),
            Map.entry("pyproject.toml", "Python project"), Map.entry("setup.py", "Python setup"),
            Map.entry("go.mod", "Go module"), Map.entry("cargo.toml", "Rust crate"),
            Map.entry("gemfile", "Ruby gems"), Map.entry("composer.json", "PHP Composer"),
            Map.entry("makefile", "Make"), Map.entry("tsconfig.json", "TypeScript config"),
            Map.entry("vite.config.js", "Vite config"), Map.entry("vite.config.ts", "Vite config"),
            Map.entry("vite.config.mjs", "Vite config"), Map.entry("next.config.js", "Next.js config"),
            Map.entry("next.config.mjs", "Next.js config"), Map.entry("angular.json", "Angular config"),
            Map.entry("webpack.config.js", "Webpack config"), Map.entry("eslint.config.js", "ESLint config"),
            Map.entry("application.properties", "Spring Boot config"),
            Map.entry("application.yml", "Spring Boot config"), Map.entry("application.yaml", "Spring Boot config"),
            Map.entry(".env.example", "Environment template"));

    /** Build files that make their folder a module. */
    private static final Map<String, String> MODULE_FILES = Map.ofEntries(
            Map.entry("pom.xml", "Maven"), Map.entry("build.gradle", "Gradle"), Map.entry("build.gradle.kts", "Gradle"),
            Map.entry("package.json", "npm"), Map.entry("go.mod", "Go"), Map.entry("cargo.toml", "Rust"),
            Map.entry("pyproject.toml", "Python"), Map.entry("requirements.txt", "Python"),
            Map.entry("setup.py", "Python"), Map.entry("composer.json", "PHP"), Map.entry("gemfile", "Ruby"));

    private static final Pattern WORKFLOW = Pattern.compile("\\.github/workflows/[^/]+\\.ya?ml");

    /** Entry points that are recognised wherever they are (outside test folders). */
    private static final Pattern ENTRY_ANYWHERE = Pattern.compile(
            "[A-Za-z0-9]*Application\\.(java|kt)|Main\\.(java|kt)|main\\.(py|go|rs|c|cpp)|app\\.py|manage\\.py"
                    + "|server\\.(js|ts|mjs)|Program\\.cs");
    /** Common file names that are entry points only at the root of the repository, a module or a src folder. */
    private static final Pattern ENTRY_AT_ROOT = Pattern.compile("(index|main)\\.(js|jsx|ts|tsx|mjs)");

    private RepoFactsCollector() {
    }

    /** @param filePaths paths of all files (blobs) in the repository tree */
    public static RepoFacts collect(List<String> filePaths) {
        List<String> paths = filePaths.stream()
                .map(path -> path.replace('\\', '/'))
                .filter(path -> !path.isBlank() && !inSkippedFolder(path))
                .sorted()
                .toList();

        Map<String, Module> modules = modules(paths);
        return new RepoFacts(
                paths.size(),
                languages(paths),
                modules.values().stream().limit(MAX_MODULES).toList(),
                buildFiles(paths),
                topLevelFolders(paths),
                paths.stream().filter(path -> !path.contains("/")).limit(MAX_TOP_LEVEL).toList(),
                entryPoints(paths, modules.keySet()),
                readme(paths));
    }

    private static List<LanguageCount> languages(List<String> paths) {
        Map<String, Integer> counts = new HashMap<>();
        for (String path : paths) {
            String language = LANGUAGES.get(extension(path));
            if (language != null) {
                counts.merge(language, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_LANGUAGES)
                .map(entry -> new LanguageCount(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static Map<String, Module> modules(List<String> paths) {
        Map<String, Module> modules = new TreeMap<>();
        for (String path : paths) {
            String kind = MODULE_FILES.get(fileName(path).toLowerCase(Locale.ROOT));
            if (kind != null) {
                String folder = folder(path);
                modules.putIfAbsent(folder, new Module(folder, kind));
            }
        }
        return modules;
    }

    private static List<ConfigFile> buildFiles(List<String> paths) {
        List<ConfigFile> found = new ArrayList<>();
        for (String path : paths) {
            String kind = BUILD_FILES.get(fileName(path).toLowerCase(Locale.ROOT));
            if (kind == null && WORKFLOW.matcher(path).matches()) {
                kind = "GitHub Actions workflow";
            }
            if (kind != null) {
                found.add(new ConfigFile(path, kind));
            }
        }
        return found.stream().limit(MAX_BUILD_FILES).toList();
    }

    private static List<Folder> topLevelFolders(List<String> paths) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String path : paths) {
            int slash = path.indexOf('/');
            if (slash > 0) {
                counts.merge(path.substring(0, slash), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_TOP_LEVEL)
                .map(entry -> new Folder(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static List<String> entryPoints(List<String> paths, Set<String> moduleFolders) {
        List<String> found = new ArrayList<>();
        for (String path : paths) {
            if (isTestPath(path)) {
                continue;
            }
            String name = fileName(path);
            String folder = folder(path);
            boolean rootLike = folder.equals(".") || moduleFolders.contains(folder)
                    || folder.equals("src") || folder.endsWith("/src");
            if (ENTRY_ANYWHERE.matcher(name).matches() || (rootLike && ENTRY_AT_ROOT.matcher(name).matches())) {
                found.add(path);
            }
        }
        return found.stream()
                .sorted(Comparator.comparingInt((String path) -> path.split("/").length).thenComparing(path -> path))
                .limit(MAX_ENTRY_POINTS)
                .toList();
    }

    private static String readme(List<String> paths) {
        return paths.stream()
                .filter(path -> !path.contains("/"))
                .filter(path -> path.toLowerCase(Locale.ROOT).matches("readme(\\.(md|markdown|txt|rst))?"))
                .findFirst()
                .orElse(null);
    }

    private static boolean inSkippedFolder(String path) {
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if (SKIP_DIRS.contains(parts[i].toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTestPath(String path) {
        String lower = "/" + path.toLowerCase(Locale.ROOT);
        return lower.contains("/test/") || lower.contains("/tests/") || lower.contains("/__tests__/")
                || lower.contains(".test.") || lower.contains(".spec.");
    }

    private static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String folder(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "." : path.substring(0, slash);
    }

    private static String extension(String path) {
        String name = fileName(path);
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
