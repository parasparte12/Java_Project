package com.parasparte12.javaproject.services.evaluation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.services.evaluation.RetrievalMetrics.QuestionScore;
import com.parasparte12.javaproject.services.evaluation.RetrievalMetrics.RetrievedChunk;
import com.parasparte12.javaproject.services.evaluation.RetrievalMetrics.Summary;

class RetrievalMetricsTest {

    private static RetrievedChunk chunk(String path) {
        return new RetrievedChunk(path, "text of " + path);
    }

    @Test
    void pathMatchingRules() {
        assertTrue(RetrievalMetrics.pathMatches("README.md", "README.md"));
        assertTrue(RetrievalMetrics.pathMatches("docs/README.md", "readme.md"));
        assertTrue(RetrievalMetrics.pathMatches("src/App.java", "./src/App.java"));
        assertTrue(RetrievalMetrics.pathMatches("src/auth/Login.java", "src/auth/"));
        assertTrue(RetrievalMetrics.pathMatches("backend/src/auth/Login.java", "src/auth/"));

        assertFalse(RetrievalMetrics.pathMatches("src/MyREADME.md", "README.md"));
        assertFalse(RetrievalMetrics.pathMatches("src/authority/X.java", "src/auth/"));
        assertFalse(RetrievalMetrics.pathMatches("README.md", ""));
    }

    @Test
    void hitAndRankOfFirstMatchingChunk() {
        List<RetrievedChunk> chunks = List.of(chunk("a.java"), chunk("b.java"), chunk("src/Target.java"), chunk("Target.java"));

        QuestionScore score = RetrievalMetrics.score(List.of("Target.java"), List.of(), chunks, 8);

        assertTrue(score.hit());
        assertEquals(3, score.firstHitRank());
        assertEquals(1.0 / 3, score.reciprocalRank(), 1e-9);
        assertEquals(4, score.chunksReturned());
        assertNull(score.keywordRecall());
    }

    @Test
    void matchOutsideTopKIsAMiss() {
        List<RetrievedChunk> chunks = List.of(chunk("a.java"), chunk("b.java"), chunk("Target.java"));

        QuestionScore score = RetrievalMetrics.score(List.of("Target.java"), List.of(), chunks, 2);

        assertFalse(score.hit());
        assertNull(score.firstHitRank());
        assertEquals(0.0, score.reciprocalRank());
        assertEquals(2, score.chunksReturned());
    }

    @Test
    void keywordRecallIsShareOfKeywordsFoundIgnoringCase() {
        List<RetrievedChunk> chunks = List.of(new RetrievedChunk("a.java", "class UserService { OAuth2 }"));

        QuestionScore score = RetrievalMetrics.score(List.of("x"), List.of("userservice", "oauth2", "jwt", " "), chunks, 8);

        assertEquals(2.0 / 3, score.keywordRecall(), 1e-9);
    }

    @Test
    void summaryAveragesOverQuestions() {
        List<QuestionScore> scores = List.of(
                new QuestionScore(true, 1, 8, 1.0),
                new QuestionScore(true, 2, 6, null),
                new QuestionScore(false, null, 4, 0.0));

        Summary summary = RetrievalMetrics.summarize(scores);

        assertEquals(3, summary.questionCount());
        assertEquals(2.0 / 3, summary.hitAtK(), 1e-9);
        assertEquals((1.0 + 0.5 + 0.0) / 3, summary.mrr(), 1e-9);
        assertEquals(6.0, summary.avgChunks(), 1e-9);
        assertEquals(0.5, summary.keywordRecall(), 1e-9); // only the two questions that had keywords
    }

    @Test
    void emptySummaryIsZero() {
        Summary summary = RetrievalMetrics.summarize(List.of());

        assertEquals(0, summary.questionCount());
        assertEquals(0.0, summary.hitAtK());
        assertNull(summary.keywordRecall());
    }
}
