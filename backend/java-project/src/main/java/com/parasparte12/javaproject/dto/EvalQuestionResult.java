package com.parasparte12.javaproject.dto;

import java.util.List;

/** How one question did in an evaluation run. {@code firstHitRank} is 1-based, or null for a miss. */
public record EvalQuestionResult(
        String question,
        List<String> expectedPaths,
        boolean hit,
        Integer firstHitRank,
        int chunksReturned,
        Double keywordRecall,
        List<String> topPaths) {
}
