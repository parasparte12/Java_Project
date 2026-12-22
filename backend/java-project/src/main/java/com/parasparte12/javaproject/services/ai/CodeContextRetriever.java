package com.parasparte12.javaproject.services.ai;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.entity.Repository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CodeContextRetriever {

    private static final String NO_MATCHES = "(no matching code chunks found)";

    private final VectorStore vectorStore;
    private final CitationMapper citationMapper;

    /** Retrieval for chat: the ranked chunks turned into prompt text and citations. */
    public RetrievedContext retrieve(Repository repository, String question) {
        var documents = search(repository, question);

        var citations = documents.stream()
                .map(citationMapper::fromDocument)
                .distinct()
                .toList();

        var contextText = documents.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        if (contextText.isBlank()) {
            contextText = NO_MATCHES;
        }

        return new RetrievedContext(citations, contextText);
    }

    /**
     * The ranked chunks for a question, best first. Chat and the evaluation harness both use this,
     * so an evaluation measures exactly what chat gets.
     */
    public List<Document> search(Repository repository, String question) {
        // Only search chunks of this repository, and only those of its active indexing run,
        // so chunks of a re-index that is still running (or failed) never show up.
        var b = new FilterExpressionBuilder();
        var byRepo = b.eq(RagSettings.METADATA_REPO_ID, repository.getId().toString());
        String activeRunId = repository.getActiveIndexRunId();
        var filter = activeRunId == null
                ? byRepo.build() // index built before run ids existed
                : b.and(byRepo, b.eq(RagSettings.METADATA_RUN_ID, activeRunId)).build();

        var search = SearchRequest.builder()
                .query(question)
                .topK(topK())
                .filterExpression(filter)
                .build();

        return vectorStore.similaritySearch(search);
    }

    /** How many chunks {@link #search} returns at most. */
    public int topK() {
        return RagSettings.TOP_K_CHUNKS;
    }
}
