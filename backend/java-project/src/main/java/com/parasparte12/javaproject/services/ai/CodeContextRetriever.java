package com.parasparte12.javaproject.services.ai;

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

    public RetrievedContext retrieve(Repository repository, String question) {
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
                .topK(RagSettings.TOP_K_CHUNKS)
                .filterExpression(filter)
                .build();

        var documents = vectorStore.similaritySearch(search);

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
}