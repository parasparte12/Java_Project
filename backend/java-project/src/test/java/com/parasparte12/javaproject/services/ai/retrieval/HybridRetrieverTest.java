package com.parasparte12.javaproject.services.ai.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.services.ai.RagProperties;

/** Unit tests with mocked vector store and keyword search: no Postgres or Ollama needed. */
class HybridRetrieverTest {

    private static final String PREFIX = "Represent this sentence for searching relevant passages: ";

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final KeywordSearch keywordSearch = mock(KeywordSearch.class);
    private final Repository repo = Repository.builder().id(UUID.randomUUID()).activeIndexRunId("run-1").build();

    private static RagProperties properties(boolean hybrid, int topK) {
        return new RagProperties(hybrid, topK, 24, 0.45, 10, 6, 4000, PREFIX, 4, true);
    }

    private static Document doc(String id, String path, String text) {
        return new Document(id, text, Map.of("filePath", path));
    }

    private static List<String> ids(List<Document> documents) {
        return documents.stream().map(Document::getId).toList();
    }

    @Test
    void disabledHybridIsPlainVectorSearchAsBefore() {
        List<Document> vectorResult = List.of(doc("1", "a.java", "a"));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(vectorResult);
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(false, 8));

        List<Document> result = retriever.search(repo, "How does login work?");

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertEquals("How does login work?", request.getValue().getQuery());
        assertEquals(8, request.getValue().getTopK());
        assertEquals(SearchRequest.SIMILARITY_THRESHOLD_ACCEPT_ALL, request.getValue().getSimilarityThreshold());
        assertSame(vectorResult, result);
        verifyNoInteractions(keywordSearch);
    }

    @Test
    void hybridUsesQueryPrefixThresholdAndCandidateK() {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(keywordSearch.search(any(), any(), anyInt())).thenReturn(List.of());
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));

        List<Document> result = retriever.search(repo, "How does login work?");

        ArgumentCaptor<SearchRequest> request = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(request.capture());
        assertEquals(PREFIX + "How does login work?", request.getValue().getQuery());
        assertEquals(24, request.getValue().getTopK());
        assertEquals(0.45, request.getValue().getSimilarityThreshold(), 1e-12);
        verify(keywordSearch, never()).rootReadmeChunks(any(), anyInt()); // not an overview question
        verify(keywordSearch, never()).search(any(), any(), anyInt()); // no exact name in the question
        assertTrue(result.isEmpty(), "nothing relevant means no chunks, not random ones");
    }

    @Test
    void overviewQuestionPutsTheRootReadmeFirst() {
        // Baseline: README.md was never retrieved for this question, only Java files.
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(
                doc("j1", "src/main/java/demo/RepoService.java", "class RepoService"),
                doc("j2", "src/main/java/demo/ChatService.java", "class ChatService"),
                doc("j3", "src/main/java/demo/UserService.java", "class UserService")));
        when(keywordSearch.rootReadmeChunks(repo, 3)).thenReturn(List.of(doc("readme", "README.md", "# RepoLens")));
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));

        List<Document> result = retriever.search(repo, "What is the purpose of this project?");

        assertEquals("readme", result.get(0).getId());
    }

    /* ---------- regressions from the first hybrid evaluation, as synthetic candidate lists ---------- */

    @Test
    void routesQuestionFindsControllersAboveFrontendApiFiles() {
        // Hybrid v1 missed this: word matches on "api" and "routes" lifted api.js, useRepos.js and App.jsx.
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        List<Document> vector = List.of(
                doc("api", "frontend/src/lib/api.js", "export const api = { apiFetch }"),
                doc("useRepos", "frontend/src/hooks/useRepos.js", "api.listRepos"),
                doc("useAuth", "frontend/src/hooks/useAuth.js", "api.me"),
                doc("app", "frontend/src/App.jsx", "<Routes><Route path"),
                doc("repoCtl", "backend/src/main/java/demo/controllers/RepoController.java", "@RequestMapping(\"/api/repos\")"),
                doc("chatCtl", "backend/src/main/java/demo/controllers/ChatController.java", "@RequestMapping(\"/api/chat\")"),
                doc("authCtl", "backend/src/main/java/demo/controllers/AuthController.java", "@RequestMapping(\"/api/auth\")"),
                doc("other", "backend/src/main/java/demo/services/RepoService.java", "class RepoService"));
        List<Document> wordMatches = List.of(vector.get(0), vector.get(1), vector.get(3));

        List<Document> result = retriever.combine(
                QueryTerms.parse("How are the API endpoints or routes defined?"), vector, wordMatches, List.of());

        assertEquals("repoCtl", result.get(0).getId());
        assertTrue(ids(result).containsAll(List.of("repoCtl", "chatCtl", "authCtl")));
    }

    @Test
    void namedClassRanksFirstEvenWhenOtherFilesShareAWord() {
        // Hybrid v1: api.js, useRepos.js and RepoService.java ranked above GithubApiClient.java.
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        Document client = doc("client", "backend/src/main/java/demo/github/GithubApiClient.java",
                "public class GithubApiClient { getRepoTree(...) }");
        List<Document> vector = List.of(
                doc("api", "frontend/src/lib/api.js", "fetch(`${base}/api/repos`)"),
                doc("useRepos", "frontend/src/hooks/useRepos.js", "fetch repos"),
                doc("repoService", "backend/src/main/java/demo/RepoService.java", "githubApiClient.listUserRepos"),
                doc("indexing", "backend/src/main/java/demo/IndexingService.java", "fetch the tree"),
                client);
        List<Document> keyword = List.of(vector.get(2), client, vector.get(0));

        List<Document> result = retriever.combine(
                QueryTerms.parse("How does GithubApiClient fetch the repository tree?"), vector, keyword, List.of());

        assertEquals("client", result.get(0).getId());
    }

    @Test
    void unnamedQuestionKeepsTheBestVectorResultFirst() {
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        List<Document> vector = List.of(
                doc("client", "backend/src/main/java/demo/github/GithubApiClient.java", "getFileContent"),
                doc("api", "frontend/src/lib/api.js", "fetch"),
                doc("useRepos", "frontend/src/hooks/useRepos.js", "fetch"));

        List<Document> result = retriever.combine(
                QueryTerms.parse("How does the backend fetch files from GitHub?"), vector, List.of(vector.get(1)), List.of());

        assertEquals("client", result.get(0).getId());
    }

    @Test
    void testsQuestionKeepsTheTestFileAboveReadmeAndServices() {
        // Hybrid v1: README.md and IndexingService.java ("run" matched runId) ranked above the test file.
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        List<Document> vector = List.of(
                doc("test", "backend/src/test/java/demo/IndexingServiceTest.java", "@Test void run()"),
                doc("readme", "README.md", "Run the tests with ./mvnw test"),
                doc("indexing", "backend/src/main/java/demo/IndexingService.java", "String runId"));
        List<Document> wordMatches = List.of(vector.get(1), vector.get(2));

        List<Document> result = retriever.combine(
                QueryTerms.parse("Where are the tests and how are they run?"), vector, wordMatches, List.of());

        assertEquals("test", result.get(0).getId());
    }

    @Test
    void loginQuestionStillLiftsTheOAuthServiceFromRankSeven() {
        // Baseline rank 7, hybrid v1 rank 2: the win should stay (top 3).
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        List<Document> vector = List.of(
                doc("loginPage", "frontend/src/pages/LoginPage.jsx", "Sign in with GitHub"),
                doc("authCtl", "backend/src/main/java/demo/controllers/AuthController.java", "login-url"),
                doc("readme", "README.md", "GitHub login"),
                doc("landing", "frontend/src/pages/LandingPage.jsx", "Get started"),
                doc("userService", "backend/src/main/java/demo/services/UserService.java", "upsertFromGitHub"),
                doc("cors", "backend/src/main/java/demo/config/CorsConfig.java", "allowed origins"),
                doc("oauth", "backend/src/main/java/demo/security/GithubOAuth2UserService.java", "loadUser"));

        List<Document> result = retriever.combine(
                QueryTerms.parse("How does GitHub login work?"), vector, List.of(), List.of());

        assertTrue(ids(result).indexOf("oauth") <= 2, "rank was " + (ids(result).indexOf("oauth") + 1));
    }

    @Test
    void keywordOnlyChunksNeedAnExactTerm() {
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));
        QueryTerms terms = QueryTerms.parse("How does CitationMapper parse JSON?");
        List<Document> vector = List.of(doc("v1", "src/ChatService.java", "uses citations"));
        List<Document> keyword = List.of(
                doc("k-exact", "src/ai/CitationMapper.java", "class CitationMapper"),
                doc("k-weak", "src/Other.java", "parse some json"),
                doc("v1", "src/ChatService.java", "uses citations"));

        List<Document> result = retriever.combine(terms, vector, keyword, List.of());

        assertEquals(List.of("k-exact", "v1"), ids(result));
    }

    @Test
    void resultIsLimitedToTopK() {
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 2));
        List<Document> vector = List.of(doc("1", "a.java", ""), doc("2", "b.java", ""), doc("3", "c.java", ""));

        List<Document> result = retriever.combine(QueryTerms.parse("anything here"), vector, List.of(), List.of());

        assertEquals(List.of("1", "2"), ids(result));
    }
}
