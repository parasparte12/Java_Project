package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A cheap rerank step that runs after fusion: small score changes based on the file path and the question.
 * No model call, so it costs microseconds. Plain Java, no Spring.
 *
 * <p>Boosts are measured in RRF units (the score of rank 1 in one list), so "+1 unit" means
 * "as good as being found first by one more search".
 */
public final class LocalReranker {

    /** One fused search result. {@code score} is the fused RRF score. */
    public record Candidate(String id, String filePath, String text, double score) {
    }

    /** The file is named in the question, for example "CryptoConfig" or "pom.xml". */
    static final double FILE_NAME_MATCH = 2.0;
    /** The chunk contains an exact identifier from the question. */
    static final double IDENTIFIER_IN_TEXT = 0.5;
    /** A word of the question appears in the path ("login" in LoginPage.jsx); counted at most 3 times. */
    static final double PATH_WORD = 0.15;
    private static final int MAX_PATH_WORDS = 3;
    /** The path fits the topic of the question ("data model" and an entity/ folder). */
    static final double INTENT_PATH = 0.3;
    /** Overview question and the root README. */
    static final double OVERVIEW_ROOT_README = 1.5;
    /** Overview question and another README or a docs/ file. */
    static final double OVERVIEW_OTHER_DOC = 0.5;
    /** Overview question and an entry point or build file. */
    static final double OVERVIEW_ENTRY = 0.3;
    /** Lock files, minified, generated or build output: rarely what a question is about. */
    static final double GENERATED_PENALTY = -1.0;

    /** Question words that hint at a topic, and path parts that belong to that topic. */
    private static final Map<Set<String>, Set<String>> INTENTS = Map.of(
            Set.of("login", "auth", "authentication", "oauth", "signin", "logout", "token"),
            Set.of("auth", "login", "oauth", "security", "token"),
            Set.of("model", "entity", "entities", "schema", "database", "table", "tables"),
            Set.of("entity", "entities", "model", "models", "schema", "domain", "migration"),
            Set.of("config", "configuration", "configured", "settings", "properties", "environment"),
            Set.of("config", "properties", "settings", "application.yml", "application.yaml", ".env"),
            Set.of("test", "tests", "testing", "tested"),
            Set.of("test", "spec"),
            Set.of("route", "routes", "endpoint", "endpoints", "api", "controller", "controllers", "rest"),
            Set.of("controller", "route", "router", "endpoint", "/api/"),
            Set.of("build", "dependencies", "dependency", "maven", "gradle", "npm"),
            Set.of("pom.xml", "package.json", "build.gradle", "requirements.txt", "pyproject.toml", "go.mod"),
            Set.of("entry", "start", "starts", "startup", "bootstrap", "main"),
            Set.of("main.", "application.java", "application.kt", "app.py", "index.js", "server."));

    private static final Set<String> ENTRY_OR_BUILD_FILES = Set.of(
            "pom.xml", "package.json", "build.gradle", "build.gradle.kts", "requirements.txt", "pyproject.toml",
            "go.mod", "cargo.toml", "docker-compose.yml", "dockerfile", "makefile", "main.java", "main.py",
            "app.py", "main.go", "main.rs", "main.jsx", "main.tsx", "main.js", "main.ts", "index.js", "server.js");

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

    static double boostInUnits(Candidate candidate, QueryTerms terms) {
        String path = candidate.filePath() == null ? "" : candidate.filePath().toLowerCase(Locale.ROOT);
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        String baseName = fileName.contains(".") ? fileName.substring(0, fileName.indexOf('.')) : fileName;
        String text = candidate.text() == null ? "" : candidate.text().toLowerCase(Locale.ROOT);

        double boost = 0;
        if (namesThisFile(path, baseName, terms)) {
            boost += FILE_NAME_MATCH;
        }
        if (terms.identifiers().stream().anyMatch(id -> text.contains(id.toLowerCase(Locale.ROOT)))) {
            boost += IDENTIFIER_IN_TEXT;
        }
        long pathWords = terms.words().stream().filter(word -> word.length() >= 4 && path.contains(word)).count();
        boost += PATH_WORD * Math.min(MAX_PATH_WORDS, pathWords);
        if (matchesIntent(path, terms)) {
            boost += INTENT_PATH;
        }
        if (terms.overview()) {
            boost += overviewBoost(path, fileName);
        }
        if (looksGenerated(path, fileName)) {
            boost += GENERATED_PENALTY;
        }
        return boost;
    }

    /** True if the chunk's file is named in the question, or the chunk contains an exact identifier from it. */
    public static boolean isExactMatch(Candidate candidate, QueryTerms terms) {
        String path = candidate.filePath() == null ? "" : candidate.filePath().toLowerCase(Locale.ROOT);
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        String baseName = fileName.contains(".") ? fileName.substring(0, fileName.indexOf('.')) : fileName;
        String text = candidate.text() == null ? "" : candidate.text().toLowerCase(Locale.ROOT);
        return namesThisFile(path, baseName, terms)
                || terms.identifiers().stream().anyMatch(id -> text.contains(id.toLowerCase(Locale.ROOT)));
    }

    private static boolean namesThisFile(String path, String baseName, QueryTerms terms) {
        boolean byFileName = terms.fileNames().stream()
                .anyMatch(name -> path.equals(name) || path.endsWith("/" + name));
        boolean byIdentifier = !baseName.isEmpty() && terms.identifiers().stream()
                .anyMatch(id -> id.toLowerCase(Locale.ROOT).equals(baseName));
        return byFileName || byIdentifier;
    }

    private static boolean matchesIntent(String path, QueryTerms terms) {
        for (Map.Entry<Set<String>, Set<String>> intent : INTENTS.entrySet()) {
            boolean asked = terms.words().stream().anyMatch(intent.getKey()::contains);
            if (asked && intent.getValue().stream().anyMatch(path::contains)) {
                return true;
            }
        }
        return false;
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
