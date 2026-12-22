package com.parasparte12.javaproject.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EvalRunResponse(
        UUID id,
        String label,
        String retrievalMode,
        int k,
        int questionCount,
        double hitAtK,
        double mrr,
        double avgChunks,
        Double keywordRecall,
        List<EvalQuestionResult> results,
        Instant createdAt) {
}
