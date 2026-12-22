package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A cheap rerank step that runs after fusion: small score changes based on the file path and the question.
 * No model call, so it costs microseconds. Plain Java, no Spring.
 *
 * <p>Boosts are measured in RRF units (the score of rank 1 in one list). There are two kinds:
 * <ul>
 *   <li><b>Strong</b>: the question names the file or an identifier in the chunk, or asks for an overview and
 *       the file is the README. These may move a chunk to the top.</li>
 *   <li><b>Weak path signals</b>: a question word is a word of the file name, or the path fits the topic of
 *       the question. Together they are capped at {@link #PATH_SIGNAL_CAP}, so with the default RRF k of 10 a
 *       chunk can climb only a few places on its path alone and cannot beat a much better vector rank.</li>
 * </ul>
 */
public final class LocalReranker {

    /** One fused search result. {@code score} is the fused RRF score. */
    public record Candidate(String id, String filePath, String text, double score) {
    }

    /** The file is named in the question, for example "CryptoConfig" or "pom.xml". */
    static final double FILE_NAME_MATCH = 2.0;
    /** The chunk contains an exact identifier from the question. */
    static final double IDENTIFIER_IN_TEXT = 0.5;
    /** A question word is one of the words of the file name ("login" and LoginPage.jsx). */
    static final double NAME_WORD = 0.15;
    /** The path fits the topic of the question ("data model" and an entity/ folder). */
    static final double TOPIC_PATH = 0.3;
    /** Upper limit for NAME_WORD + TOPIC_PATH together. */
    static final double PATH_SIGNAL_CAP = 0.4;
    /** Overview question and the root README. */
    static final double OVERVIEW_ROOT_README = 1.5;
    /** Overview question and another README or a docs/ file. */
    static final double OVERVIEW_OTHER_DOC = 0.5;
    /** Overview question and an entry point or build file. */
    static final double OVERVIEW_ENTRY = 0.3;
    /** Lock files, minified, generated or build output: rarely what a question is about. */
    static final double GENERATED_PENALTY = -1.0;

    /**
     * Words that appear in many file names or are too vague to say which file is meant. They never count as
     * name words; topics such as tests or configuration are handled by the topic hints instead.
     */
    private static final Set<String> GENERIC_WORDS = Set.of(
            "api", "app", "application", "project", "main", "src", "source", "lib", "data", "file", "repo",
            "repository", "index", "test", "config", "service", "util", "helper", "code", "java", "class",
            "function", "method", "type", "model", "base", "common", "core", "default", "new", "get", "set");

    /** Question words that hint at a topic, and path parts that belong to that topic. */
    private static final Map<Set<String>, Set<String>> TOPICS = Map.of(
            Set.of("login", "auth", "authentication", "oauth", "signin", "logout", "token"),
            Set.of("auth", "login", "oauth", "security", "token"),
            Set.of("model", "entity", "entities", "schema", "database", "table", "tables"),
            Set.of("entity", "entities", "/model", "schema", "domain", "migration"),
            Set.of("config", "configuration", "configured", "settings", "properties", "environment"),
            Set.of("config", "properties", "settings", "application.yml", "application.yaml", ".env"),
            Set.of("test", "tests", "testing", "tested"),
            Set.of("test", "spec"),
            Set.of("route", "routes", "endpoint", "endpoints", "controller", "controllers", "rest"),
            Set.of("controller", "route", "router", "endpoint"),
            Set.of("build", "dependencies", "dependency", "maven", "gradle", "npm"),
            Set.of("pom.xml", "package.json", "build.gradle", "requirements.txt", "pyproject.toml", "go.mod"),
            Set.of("entry", "start", "starts", "startup", "bootstrap"),
            Set.of("/main.", "application.java", "application.kt", "/app.py", "/index.js", "/server."));

    private static final Set<String> ENTRY_OR_BUILD_FILES = Set.of(
            "pom.xml", "package.json", "build.gradle", "build.gradle.kts", "requirements.txt", "pyproject.toml",
            "go.mod", "cargo.toml", "docker-compose.yml", "dockerfile", "makefile", "main.java", "main.py",
            "app.py", "main.go", "main.rs", "main.jsx", "main.tsx", "main.js", "main.ts", "index.js", "server.js");

    /** Splits "GithubOAuth2UserService" into Github, O, Auth2, User, Service; also splits on - _ and dots. */
    private static final Pattern NAME_SPLIT = Pattern.compile(
            "(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|[^A-Za-z0-9]+");

    private LocalReranker() {
    }

    /** Returns the candidates with adjusted scores, best first. Ties keep their fused order. */
    public static List<Candidate> rerank(List<Candidate> candidates, QueryTerms terms, int rrfK) {
        double unit = RankFusion.unit(rrfK);
        List<Candidate> result = new ArrayList<>(candidates.size());
        for (Candidate candidate : candidates) {
            double boost = boostInUnits(candidate, terms) * unit;
            result.add(new Candidate(candidate.id(), candidate.filePath(), candidate.text(), candidate.score() + boost));
        }
        result.sort(Comparator.comparingDouble(Candidate::score).reversed());
        return result;
    }

    /** True if the chunk's file is named in the question, or the chunk contains an exact identifier from it. */
    public static boolean isExactMatch(Candidate candidate, QueryTerms terms) {
        String path = lowerPath(candidate);
        String text = candidate.text() == null ? "" : candidate.text().toLowerCase(Locale.ROOT);
        return namesThisFile(path, terms)
                || terms.identifiers().stream().anyMatch(id -> text.contains(id.toLowerCase(Locale.ROOT)));
    }

    static double boostInUnits(Candidate candidate, QueryTerms terms) {
        String path = lowerPath(candidate);
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        String text = candidate.text() == null ? "" : candidate.text().toLowerCase(Locale.ROOT);

        double boost = 0;
        if (namesThisFile(path, terms)) {
            boost += FILE_NAME_MATCH;
        }
        if (terms.identifiers().stream().anyMatch(id -> text.contains(id.toLowerCase(Locale.ROOT)))) {
            boost += IDENTIFIER_IN_TEXT;
        }
        boost += Math.min(PATH_SIGNAL_CAP, pathSignals(candidate.filePath(), path, terms));
        if (terms.overview()) {
            boost += overviewBoost(path, fileName);
        }
        if (looksGenerated(path, fileName)) {
            boost += GENERATED_PENALTY;
        }
        return boost;
    }

    /** NAME_WORD per question word that is a word of the file name, plus TOPIC_PATH, before the cap. */
    private static double pathSignals(String originalPath, String path, QueryTerms terms) {
        Set<String> nameWords = fileNameWords(originalPath);
        Set<String> matchedWords = terms.words().stream()
                .filter(word -> !GENERIC_WORDS.contains(word) && nameWords.contains(stem(word)))
                .collect(Collectors.toSet());

        double signals = NAME_WORD * matchedWords.size();
        String slashPath = "/" + path;
        for (Map.Entry<Set<String>, Set<String>> topic : TOPICS.entrySet()) {
            // A word that already counted as a name word does not count again as a topic hint.
            boolean asked = terms.words().stream()
                    .anyMatch(word -> topic.getKey().contains(word) && !matchedWords.contains(word));
            if (asked && topic.getValue().stream().anyMatch(slashPath::contains)) {
                signals += TOPIC_PATH;
                break;
            }
        }
        return signals;
    }

    /**
     * Stemmed lower-case words of the file name without extension, for example LoginPage.jsx -> login, page.
     * Generic words are checked before stemming, so IndexingService gives "index" (from "indexing")
     * while index.js gives nothing.
     */
    static Set<String> fileNameWords(String filePath) {
        String path = filePath == null ? "" : filePath;
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        int dot = fileName.indexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        return Arrays.stream(NAME_SPLIT.split(baseName))
                .map(part -> part.toLowerCase(Locale.ROOT))
                .filter(part -> !part.isEmpty() && !GENERIC_WORDS.contains(part))
                .map(LocalReranker::stem)
                .collect(Collectors.toSet());
    }

    /** A very small English stemmer: indexed, indexing -> index; routes -> route; skipped -> skip. */
    static String stem(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        String stripped = w;
        if (w.length() > 5 && w.endsWith("ing")) {
            stripped = w.substring(0, w.length() - 3);
        } else if (w.length() > 4 && w.endsWith("ies")) {
            return w.substring(0, w.length() - 3) + "y";
        } else if (w.length() > 4 && w.endsWith("ed")) {
            stripped = w.substring(0, w.length() - 2);
        } else if (w.length() > 4 && (w.endsWith("ses") || w.endsWith("xes") || w.endsWith("ches") || w.endsWith("shes"))) {
            return w.substring(0, w.length() - 2);
        } else if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss")) {
            return w.substring(0, w.length() - 1);
        }
        if (!stripped.equals(w) && stripped.length() > 3
                && stripped.charAt(stripped.length() - 1) == stripped.charAt(stripped.length() - 2)
                && "aeiou".indexOf(stripped.charAt(stripped.length() - 1)) < 0) {
            stripped = stripped.substring(0, stripped.length() - 1); // skipp -> skip, runn -> run
        }
        return stripped;
    }

    private static String lowerPath(Candidate candidate) {
        return candidate.filePath() == null ? "" : candidate.filePath().toLowerCase(Locale.ROOT);
    }

    private static boolean namesThisFile(String path, QueryTerms terms) {
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        String baseName = fileName.contains(".") ? fileName.substring(0, fileName.indexOf('.')) : fileName;
        boolean byFileName = terms.fileNames().stream()
                .anyMatch(name -> path.equals(name) || path.endsWith("/" + name));
        boolean byIdentifier = !baseName.isEmpty() && terms.identifiers().stream()
                .anyMatch(id -> id.toLowerCase(Locale.ROOT).equals(baseName));
        return byFileName || byIdentifier;
    }

    private static double overviewBoost(String path, String fileName) {
        boolean readme = fileName.startsWith("readme");
        if (readme && !path.contains("/")) {
            return OVERVIEW_ROOT_README;
        }
        if (readme || path.startsWith("docs/")) {
            return OVERVIEW_OTHER_DOC;
        }
        return ENTRY_OR_BUILD_FILES.contains(fileName) ? OVERVIEW_ENTRY : 0;
    }

    private static boolean looksGenerated(String path, String fileName) {
        return fileName.endsWith(".lock") || fileName.endsWith("-lock.json") || fileName.endsWith("-lock.yaml")
                || fileName.contains(".min.") || fileName.endsWith(".map") || fileName.endsWith(".snap")
                || path.startsWith("dist/") || path.contains("/dist/")
                || path.startsWith("build/") || path.contains("/build/")
                || path.contains("/generated/") || path.contains("generated-sources");
    }
}
