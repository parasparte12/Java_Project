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
        return new RagProperties(hybrid, topK, 24, 0.45, 60, 6, 4000, PREFIX);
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
        assertTrue(result.isEmpty(), "nothing relevant means no chunks, not random ones");
    }

    @Test
    void overviewQuestionAddsTheRootReadme() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(doc("java", "src/App.java", "class App")));
        when(keywordSearch.search(any(), any(), anyInt())).thenReturn(List.of());
        when(keywordSearch.rootReadmeChunks(repo, 3)).thenReturn(List.of(doc("readme", "README.md", "# DevPilot")));
        HybridRetriever retriever = new HybridRetriever(vectorStore, keywordSearch, properties(true, 8));

        List<Document> result = retriever.search(repo, "What is the purpose of this project?");

        assertEquals(List.of("readme", "java"), ids(result));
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
