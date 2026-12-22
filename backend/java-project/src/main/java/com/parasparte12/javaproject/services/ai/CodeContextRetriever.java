package com.parasparte12.javaproject.services.ai;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.services.ai.retrieval.HybridRetriever;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CodeContextRetriever {

    private final HybridRetriever hybridRetriever;
    private final CitationMapper citationMapper;
    private final RagProperties ragProperties;

    /** Retrieval for chat: the ranked chunks turned into prompt text and citations. */
    public RetrievedContext retrieve(Repository repository, String question) {
        var documents = search(repository, question);
        if (documents.isEmpty()) {
            return RetrievedContext.empty();
        }

        var citations = documents.stream()
                .map(citationMapper::fromDocument)
                .distinct()
                .toList();

        var contextText = documents.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n\n---\n\n"));

        return new RetrievedContext(citations, contextText);
    }

    /**
     * The ranked chunks for a question, best first. Chat and the evaluation harness both use this,
     * so an evaluation measures exactly what chat gets. May be empty when nothing is relevant.
     */
    public List<Document> search(Repository repository, String question) {
        return hybridRetriever.search(repository, question);
    }

    /** Same as {@link #search(Repository, String)}, but with an explicit mode (used by the evaluation). */
    public List<Document> search(Repository repository, String question, boolean hybrid) {
        return hybridRetriever.search(repository, question, hybrid);
    }

    /** The mode chat uses: {@code app.rag.hybrid-enabled}. */
    public boolean hybridEnabled() {
        return ragProperties.hybridEnabled();
    }

    /** How many chunks {@link #search} returns at most. */
    public int topK() {
        return ragProperties.topK();
    }
}
