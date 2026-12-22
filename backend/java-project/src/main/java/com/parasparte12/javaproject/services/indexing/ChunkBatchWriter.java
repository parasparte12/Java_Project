package com.parasparte12.javaproject.services.indexing;

import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Writes chunks to the vector store so that one bad chunk cannot break a whole indexing run.
 *
 * <p>A batch is written in one call. If that fails, its chunks are written one by one and only the
 * files whose chunks still fail are reported back. The run fails instead when the store itself is
 * unavailable: Ollama or PostgreSQL cannot be reached, the embedding model is missing, or chunks of
 * several different files all fail (one bad file cannot do that).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChunkBatchWriter {

    private static final int MAX_REASON_LENGTH = 200;

    private final VectorStore vectorStore;

    /**
     * @return file path to reason, for every file that had a chunk which could not be stored (empty when all worked)
     * @throws RuntimeException when the vector store as a whole is not working
     */
    public Map<String, String> write(List<Document> batch) {
        if (batch.isEmpty()) {
            return Map.of();
        }
        try {
            vectorStore.add(batch);
            return Map.of();
        } catch (RuntimeException batchError) {
            if (isStoreUnavailable(batchError)) {
                throw batchError;
            }
            log.warn("Storing {} chunks failed ({}); retrying them one by one", batch.size(), reason(batchError));
            return retryOneByOne(batch, batchError);
        }
    }

    private Map<String, String> retryOneByOne(List<Document> batch, RuntimeException batchError) {
        Map<String, String> failedFiles = new LinkedHashMap<>();
        int stored = 0;
        for (Document chunk : batch) {
            try {
                vectorStore.add(List.of(chunk));
                stored++;
            } catch (RuntimeException chunkError) {
                if (isStoreUnavailable(chunkError)) {
                    throw chunkError;
                }
                failedFiles.putIfAbsent(filePath(chunk), "could not be stored: " + reason(chunkError));
            }
        }

        if (stored == 0 && filesIn(batch).size() > 1) {
            // Every chunk of several different files failed: the problem is the store, not one file.
            throw batchError;
        }
        return failedFiles;
    }

    /** True when the error means the store cannot work at all, so skipping files would only hide it. */
    static boolean isStoreUnavailable(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ResourceAccessException
                    || cause instanceof IOException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException
                    || cause instanceof HttpClientErrorException.NotFound) {
                return true;
            }
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                String state = sql.getSQLState();
                // 08 connection, 53 out of resources, 57 server shutting down
                if (state.startsWith("08") || state.startsWith("53") || state.startsWith("57")) {
                    return true;
                }
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    /** First line of the deepest cause, for example the PostgreSQL error, kept short. */
    static String reason(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        message = message.lines().findFirst().orElse(message).strip();
        return message.length() > MAX_REASON_LENGTH ? message.substring(0, MAX_REASON_LENGTH) + "..." : message;
    }

    private static Set<String> filesIn(List<Document> batch) {
        Set<String> paths = new LinkedHashSet<>();
        batch.forEach(chunk -> paths.add(filePath(chunk)));
        return paths;
    }

    private static String filePath(Document chunk) {
        return String.valueOf(chunk.getMetadata().get("filePath"));
    }
}
