package com.parasparte12.javaproject.dto;

import java.util.List;

/**
 * How one question did in an evaluation run. {@code firstHitRank} is 1-based, or null for a miss.
 * {@code topSimilarities} lines up with {@code topPaths}: the best vector similarity of that file's chunks,
 * or null when the file was found without vector search (keyword or README) or in runs before this field.
 */
public record EvalQuestionResult(
        String question,
        List<String> expectedPaths,
        boolean hit,
        Integer firstHitRank,
        int chunksReturned,
        Double keywordRecall,
        List<String> topPaths,
        List<Double> topSimilarities) {
}
