package com.parasparte12.javaproject.services.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Retrieval settings, read from {@code app.rag.*} in application.properties. Every value has a safe default.
 *
 * @param hybridEnabled       true: vector + keyword search with fusion and rerank. false: plain vector search
 *                            of the top {@code topK} chunks, exactly as before hybrid search existed
 * @param topK                how many chunks are given to the model at most
 * @param candidateK          how many candidates each search (vector, keyword) returns before fusion
 * @param similarityThreshold vector results below this cosine similarity (0..1) are dropped (hybrid only)
 * @param rrfK                the "k" of Reciprocal Rank Fusion; larger values flatten the rank differences.
 *                            10 keeps the vector order meaningful next to the rerank boosts
 * @param historyMessages     how many earlier chat messages are sent to the model
 * @param historyMaxChars     upper limit for the total size of those messages
 * @param queryPrefix         instruction put in front of the question before embedding it (hybrid only);
 *                            mxbai-embed-large is trained to expect it for search queries
 * @param maxCitations        how many citation chips are shown under an answer at most. Only the chips are
 *                            limited: the model still gets all {@code topK} chunks
 * @param citationsFromAnswer true: show chips for the retrieved files the answer mentions (see CitationSelector)
 */
@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(
        @DefaultValue("true") boolean hybridEnabled,
        @DefaultValue("8") int topK,
        @DefaultValue("24") int candidateK,
        @DefaultValue("0.45") double similarityThreshold,
        @DefaultValue("10") int rrfK,
        @DefaultValue("6") int historyMessages,
        @DefaultValue("4000") int historyMaxChars,
        @DefaultValue("Represent this sentence for searching relevant passages: ") String queryPrefix,
        @DefaultValue("4") int maxCitations,
        @DefaultValue("true") boolean citationsFromAnswer) {
}
