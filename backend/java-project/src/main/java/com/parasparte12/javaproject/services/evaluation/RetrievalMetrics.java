package com.parasparte12.javaproject.services.evaluation;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Scores retrieval results against the files a question is expected to find. Plain Java, no Spring.
 *
 * <ul>
 *   <li><b>hit@k</b>: did any expected file appear in the top k chunks?</li>
 *   <li><b>reciprocal rank</b>: 1 / position of the first chunk from an expected file (0 if none).
 *       The mean over all questions is the MRR.</li>
 *   <li><b>keyword recall</b>: share of the question's keywords found in the retrieved text.</li>
 * </ul>
 */
public final class RetrievalMetrics {

    /** One retrieved chunk: the file it came from and its text. */
    public record RetrievedChunk(String filePath, String text) {
    }

    /** The score of one question. {@code firstHitRank} is 1-based, or null when nothing matched. */
    public record QuestionScore(boolean hit, Integer firstHitRank, int chunksReturned, Double keywordRecall) {

        public double reciprocalRank() {
            return firstHitRank == null ? 0.0 : 1.0 / firstHitRank;
        }
    }

    /** Averages over all questions of a run. {@code keywordRecall} is null when no question had keywords. */
    public record Summary(int questionCount, double hitAtK, double mrr, double avgChunks, Double keywordRecall) {
    }

    private RetrievalMetrics() {
    }

    /**
     * True if a retrieved path matches an expected path. Matching ignores case and leading "./" or "/".
     * "README.md" matches "README.md" and "docs/README.md"; an expected path ending in "/" matches
     * every file inside that folder, for example "src/auth/".
     */
    public static boolean pathMatches(String retrievedPath, String expectedPath) {
        String retrieved = normalise(retrievedPath);
        String expected = normalise(expectedPath);
        if (retrieved.isEmpty() || expected.isEmpty()) {
            return false;
        }
        if (expected.endsWith("/")) {
            return retrieved.startsWith(expected) || retrieved.contains("/" + expected);
        }
        return retrieved.equals(expected) || retrieved.endsWith("/" + expected);
    }

    public static QuestionScore score(List<String> expectedPaths, List<String> keywords,
                                      List<RetrievedChunk> chunks, int k) {
        List<RetrievedChunk> topK = chunks.subList(0, Math.min(k, chunks.size()));

        Integer firstHitRank = null;
        for (int i = 0; i < topK.size(); i++) {
            String path = topK.get(i).filePath();
            if (expectedPaths.stream().anyMatch(expected -> pathMatches(path, expected))) {
                firstHitRank = i + 1;
                break;
            }
        }

        return new QuestionScore(firstHitRank != null, firstHitRank, topK.size(), keywordRecall(keywords, topK));
    }

    public static Summary summarize(List<QuestionScore> scores) {
        if (scores.isEmpty()) {
            return new Summary(0, 0.0, 0.0, 0.0, null);
        }
        double hitAtK = scores.stream().mapToDouble(s -> s.hit() ? 1.0 : 0.0).average().orElse(0.0);
        double mrr = scores.stream().mapToDouble(QuestionScore::reciprocalRank).average().orElse(0.0);
        double avgChunks = scores.stream().mapToInt(QuestionScore::chunksReturned).average().orElse(0.0);
        var keywordScores = scores.stream().map(QuestionScore::keywordRecall).filter(Objects::nonNull).toList();
        Double keywordRecall = keywordScores.isEmpty()
                ? null
                : keywordScores.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        return new Summary(scores.size(), hitAtK, mrr, avgChunks, keywordRecall);
    }

    private static Double keywordRecall(List<String> keywords, List<RetrievedChunk> topK) {
        List<String> wanted = keywords == null ? List.of() : keywords.stream()
                .map(word -> word.trim().toLowerCase(Locale.ROOT))
                .filter(word -> !word.isEmpty())
                .toList();
        if (wanted.isEmpty()) {
            return null;
        }
        String text = String.join("\n", topK.stream().map(c -> c.text() == null ? "" : c.text()).toList())
                .toLowerCase(Locale.ROOT);
        long found = wanted.stream().filter(text::contains).count();
        return (double) found / wanted.size();
    }

    private static String normalise(String path) {
        if (path == null) {
            return "";
        }
        String result = path.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        while (result.startsWith("./") || result.startsWith("/")) {
            result = result.startsWith("./") ? result.substring(2) : result.substring(1);
        }
        return result;
    }
}
