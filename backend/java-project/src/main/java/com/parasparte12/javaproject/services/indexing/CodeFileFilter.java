package com.parasparte12.javaproject.services.indexing;

import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * Decides which files of a GitHub repository are indexed and which are skipped.
 *
 * <p>A file is skipped when it is inside a build or dependency folder (node_modules, target,
 * dist and similar), when it is a lock file, a minified file or a hidden file such as .env,
 * when a config file looks like it holds secrets, when it is larger than the size limit,
 * or when its extension is not source code, documentation or configuration.
 */
@Component
public class CodeFileFilter {

    private static final Set<String> SKIP_DIR_PARTS = Set.of(
            "node_modules", ".git", "dist", "build", "target", ".next",
            "vendor", "__pycache__", ".idea", ".vscode", "coverage", "out");

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "java", "kt", "kts", "scala", "ts", "tsx", "js", "jsx", "mjs", "cjs",
            "py", "go", "rs", "rb", "php", "c", "h", "cpp", "hpp", "cs", "swift",
            "m", "mm", "md", "mdx", "txt", "yml", "yaml", "json", "toml", "xml",
            "properties", "gradle", "sql", "sh", "bash", "zsh", "dockerfile",
            "makefile", "html", "css", "scss", "sass", "vue", "svelte");

    private static final Set<String> SKIP_FILENAMES = Set.of(
            "package-lock.json", "yarn.lock", "pnpm-lock.yaml",
            "composer.lock", "cargo.lock", "poetry.lock");

    /** Config and data files where a "secret" in the name is a warning sign. */
    private static final Set<String> CONFIG_EXTENSIONS = Set.of(
            "json", "yml", "yaml", "toml", "xml", "properties", "txt");

    private static final Set<String> SECRET_NAME_HINTS = Set.of(
            "secret", "credential", "password", "private-key", "private_key");

    public boolean isEligible(String path, long sizeBytes, long maxFileBytes) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);

        for (String part : normalized.split("/")) {
            if (SKIP_DIR_PARTS.contains(part)) {
                return false;
            }
        }

        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        if (SKIP_FILENAMES.contains(fileName)) {
            return false;
        }
        if (fileName.startsWith(".")) {
            return false;
        }
        if (fileName.contains(".min.")) {
            return false;
        }
        if (sizeBytes > maxFileBytes) {
            return false;
        }
        if (fileName.equals("dockerfile") || fileName.equals("makefile")) {
            return true;
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        String extension = fileName.substring(dot + 1);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            return false;
        }
        return !(CONFIG_EXTENSIONS.contains(extension) && looksLikeSecretFile(fileName));
    }

    public String detectLanguage(String path) {
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        String fileName = normalized.substring(normalized.lastIndexOf('/') + 1);
        if (fileName.equals("dockerfile")) {
            return "dockerfile";
        }
        if (fileName.equals("makefile")) {
            return "makefile";
        }
        int dot = fileName.lastIndexOf('.');
        if (dot < 0) {
            return "text";
        }
        return fileName.substring(dot + 1);
    }

    private boolean looksLikeSecretFile(String fileName) {
        for (String hint : SECRET_NAME_HINTS) {
            if (fileName.contains(hint)) {
                return true;
            }
        }
        return false;
    }
}