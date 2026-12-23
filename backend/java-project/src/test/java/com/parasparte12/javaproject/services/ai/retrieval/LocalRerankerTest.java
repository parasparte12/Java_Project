package com.parasparte12.javaproject.services.ai.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.parasparte12.javaproject.services.ai.retrieval.LocalReranker.Candidate;

class LocalRerankerTest {

    private static final int RRF_K = 10;
    private static final double UNIT = RankFusion.unit(RRF_K);

    private static Candidate candidate(String id, String path, String text, double scoreInUnits) {
        return new Candidate(id, path, text, scoreInUnits * UNIT);
    }

    private static List<String> order(List<Candidate> candidates) {
        return candidates.stream().map(Candidate::id).toList();
    }

    @Test
    void fileNamedInTheQuestionMovesToTheTop() {
        QueryTerms terms = QueryTerms.parse("What does CryptoConfig do?");
        List<Candidate> candidates = List.of(
                candidate("other", "src/config/SecurityConfig.java", "class SecurityConfig", 1.0),
                candidate("crypto", "src/config/CryptoConfig.java", "class CryptoConfig", 0.9));

        assertEquals(List.of("crypto", "other"), order(LocalReranker.rerank(candidates, terms, RRF_K)));
    }

    @Test
    void rootReadmeWinsForOverviewQuestions() {
        QueryTerms terms = QueryTerms.parse("What is the purpose of this project?");
        List<Candidate> candidates = List.of(
                candidate("java", "src/main/java/App.java", "class App", 1.0),
                candidate("frontend-readme", "frontend/README.md", "# Frontend", 0.6), // 0.6 + 0.5 beats 1.0
                candidate("readme", "README.md", "# RepoLens", 0.5));

        assertEquals(List.of("readme", "frontend-readme", "java"),
                order(LocalReranker.rerank(candidates, terms, RRF_K)));
    }

    @Test
    void pathWordsAndTopicHintsBreakCloseScores() {
        QueryTerms terms = QueryTerms.parse("How does GitHub login work?");
        List<Candidate> candidates = List.of(
                candidate("readme", "README.md", "GitHub login", 1.00),
                candidate("oauth", "src/security/GithubOAuth2UserService.java", "class GithubOAuth2UserService", 0.95));

        assertEquals(List.of("oauth", "readme"), order(LocalReranker.rerank(candidates, terms, RRF_K)));
    }

    @Test
    void generatedFilesArePenalised() {
        QueryTerms terms = QueryTerms.parse("Where is the date formatting helper?");
        double penalty = LocalReranker.boostInUnits(
                new Candidate("x", "frontend/dist/assets/index.min.js", "", 0), terms);
        double normal = LocalReranker.boostInUnits(new Candidate("y", "frontend/src/lib/utils.js", "", 0), terms);

        assertEquals(LocalReranker.GENERATED_PENALTY, penalty, 1e-12);
        assertEquals(0.0, normal, 1e-12);
    }

    @Test
    void unrelatedQuestionChangesNothing() {
        QueryTerms terms = QueryTerms.parse("Why is the sky blue?");
        List<Candidate> candidates = List.of(
                candidate("a", "src/A.java", "class A", 1.0),
                candidate("b", "src/B.java", "class B", 0.5));

        List<Candidate> reranked = LocalReranker.rerank(candidates, terms, RRF_K);

        assertEquals(List.of("a", "b"), order(reranked));
        assertEquals(1.0 * UNIT, reranked.get(0).score(), 1e-12);
    }

    @Test
    void nameWordsComeFromTheFileNameNotFromFolders() {
        QueryTerms terms = QueryTerms.parse("How does indexing work?");

        assertEquals(0.0, boost("src/indexing/CodeChunker.java", terms), 1e-12);
        assertEquals(LocalReranker.NAME_WORD, boost("src/services/IndexingService.java", terms), 1e-12);
        assertEquals(0.0, boost("frontend/src/index.js", terms), 1e-12); // "index" alone is a generic name
    }

    @Test
    void genericWordsNeverCountAsNameWords() {
        QueryTerms terms = QueryTerms.parse("How does the frontend call the API?");

        assertEquals(0.0, boost("frontend/src/lib/api.js", terms), 1e-12);
        assertEquals(0.0, boost("frontend/src/App.jsx", terms), 1e-12);
    }

    @Test
    void nameWordIsNotCountedAgainAsTopic() {
        QueryTerms terms = QueryTerms.parse("How does login work?");

        assertEquals(LocalReranker.NAME_WORD, boost("frontend/src/pages/LoginPage.jsx", terms), 1e-12);
        assertEquals(LocalReranker.TOPIC_PATH, boost("backend/security/GithubOAuth2UserService.java", terms), 1e-12);
    }

    @Test
    void pathSignalsAreCapped() {
        QueryTerms terms = QueryTerms.parse("How does the login page token refresh work?");

        assertEquals(LocalReranker.PATH_SIGNAL_CAP, boost("src/auth/LoginPageTokenRefresh.jsx", terms), 1e-12);
    }

    @Test
    void pathOnlyMatchCannotBeatAMuchBetterVectorRank() {
        QueryTerms terms = QueryTerms.parse("Where are the API endpoints and routes defined?");
        // fused scores as RRF with k=10: vector rank 1 vs vector rank 9
        List<Candidate> candidates = List.of(
                new Candidate("rank1", "src/web/Server.java", "", 1.0 / 11),
                new Candidate("rank9", "src/web/RouteController.java", "", 1.0 / 19));

        assertEquals(List.of("rank1", "rank9"), order(LocalReranker.rerank(candidates, terms, RRF_K)));
    }

    @Test
    void lightStemming() {
        assertEquals("index", LocalReranker.stem("indexed"));
        assertEquals("index", LocalReranker.stem("indexing"));
        assertEquals("route", LocalReranker.stem("routes"));
        assertEquals("skip", LocalReranker.stem("skipped"));
        assertEquals("run", LocalReranker.stem("running"));
        assertEquals("dependency", LocalReranker.stem("dependencies"));
        assertEquals("class", LocalReranker.stem("class"));
        assertEquals("test", LocalReranker.stem("tests"));
    }

    private static double boost(String path, QueryTerms terms) {
        return LocalReranker.boostInUnits(new Candidate("x", path, "", 0), terms);
    }

    @Test
    void exactMatchByIdentifierInTextOrFileName() {
        QueryTerms terms = QueryTerms.parse("Who calls startIndexing in RepoController.java?");

        assertTrue(LocalReranker.isExactMatch(new Candidate("1", "src/X.java", "service.startIndexing(id)", 0), terms));
        assertTrue(LocalReranker.isExactMatch(new Candidate("2", "src/web/RepoController.java", "", 0), terms));
        assertFalse(LocalReranker.isExactMatch(new Candidate("3", "src/Other.java", "indexing starts", 0), terms));
    }
}
