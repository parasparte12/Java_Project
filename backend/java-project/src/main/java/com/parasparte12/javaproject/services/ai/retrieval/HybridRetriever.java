package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.services.ai.RagProperties;
import com.parasparte12.javaproject.services.ai.RagSettings;
import com.parasparte12.javaproject.services.ai.retrieval.LocalReranker.Candidate;
import com.parasparte12.javaproject.services.ai.retrieval.RankFusion.Fused;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Finds the code chunks for a question.
 *
 * <p>With {@code app.rag.hybrid-enabled=true}:
 * <ol>
 *   <li>vector search (meaning) with a similarity threshold,</li>
 *   <li>keyword search (exact words and identifiers) in Postgres,</li>
 *   <li>for overview questions, the first chunks of the root README,</li>
 *   <li>Reciprocal Rank Fusion of those lists, then a cheap rerank on file paths.</li>
 * </ol>
 * A chunk found only by keyword search is kept only if it contains an exact identifier or file name from the
 * question; plain word matches can only re-rank chunks that vector search already found. That keeps weak
 * chunks out, and when nothing is relevant the result is empty.
 *
 * <p>With {@code app.rag.hybrid-enabled=false} it is plain vector search of the top k, as before.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HybridRetriever {

    private static final int README_CHUNKS = 3;

    private final VectorStore vectorStore;
    private final KeywordSearch keywordSearch;
    private final RagProperties properties;

    public List<Document> search(Repository repo, String question) {
        if (!properties.hybridEnabled()) {
            return vectorSearch(repo, question, properties.topK(), null);
        }

        QueryTerms terms = QueryTerms.parse(question);
        List<Document> vector = vectorSearch(repo, withQueryPrefix(question),
                properties.candidateK(), properties.similarityThreshold());
        List<Document> keyword = keywordSearch.search(repo, terms, properties.candidateK());
        List<Document> readme = terms.overview() ? keywordSearch.rootReadmeChunks(repo, README_CHUNKS) : List.of();
        if (log.isDebugEnabled()) {
            // Turn on with logging.level.com.parasparte12.javaproject.services.ai.retrieval=DEBUG to tune the threshold.
            log.debug("Question: {} | vector (path=similarity): {} | keyword hits: {} | readme: {}", question,
                    vector.stream().map(d -> d.getMetadata().get("filePath") + "=" + formatScore(d.getScore())).toList(),
                    keyword.size(), readme.size());
        }
        return combine(terms, vector, keyword, readme);
    }

    /** Fusion, filtering and rerank. Package-private so it can be unit-tested without a database. */
    List<Document> combine(QueryTerms terms, List<Document> vector, List<Document> keyword, List<Document> readme) {
        Map<String, Document> byId = new LinkedHashMap<>();
        Stream.of(vector, keyword, readme).flatMap(List::stream).forEach(doc -> byId.putIfAbsent(doc.getId(), doc));
        Set<String> trusted = Stream.of(vector, readme).flatMap(List::stream)
                .map(Document::getId)
                .collect(Collectors.toSet());

        List<Fused> fused = RankFusion.fuse(List.of(ids(vector), ids(keyword), ids(readme)), properties.rrfK());
        List<Candidate> candidates = fused.stream()
                .map(f -> toCandidate(byId.get(f.id()), f.score()))
                .filter(c -> trusted.contains(c.id()) || LocalReranker.isExactMatch(c, terms))
                .toList();

        return LocalReranker.rerank(candidates, terms, properties.rrfK()).stream()
                .limit(properties.topK())
                .map(c -> byId.get(c.id()))
                .toList();
    }

    private List<Document> vectorSearch(Repository repo, String query, int topK, Double threshold) {
        // Only chunks of this repository, and only those of its active indexing run.
        var b = new FilterExpressionBuilder();
        var byRepo = b.eq(RagSettings.METADATA_REPO_ID, repo.getId().toString());
        String activeRunId = repo.getActiveIndexRunId();
        var filter = activeRunId == null
                ? byRepo.build() // index built before run ids existed
                : b.and(byRepo, b.eq(RagSettings.METADATA_RUN_ID, activeRunId)).build();

        var request = SearchRequest.builder().query(query).topK(topK).filterExpression(filter);
        if (threshold != null) {
            request.similarityThreshold(threshold);
        }
        return vectorStore.similaritySearch(request.build());
    }

    /** The embedding model's search instruction, then exactly one space, then the question. */
    private String withQueryPrefix(String question) {
        String prefix = properties.queryPrefix() == null ? "" : properties.queryPrefix().strip();
        return prefix.isEmpty() ? question : prefix + " " + question;
    }

    private static String formatScore(Double score) {
        return score == null ? "?" : String.format(Locale.ROOT, "%.3f", score);
    }

    private static List<String> ids(List<Document> documents) {
        return documents.stream().map(Document::getId).toList();
    }

    private static Candidate toCandidate(Document doc, double score) {
        Object path = doc.getMetadata().get("filePath");
        return new Candidate(doc.getId(), path == null ? "" : String.valueOf(path), doc.getText(), score);
    }
}
