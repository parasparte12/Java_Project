package com.parasparte12.javaproject.services.indexing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.client.ResourceAccessException;

/** The vector store is a mock: no Postgres or Ollama needed. */
class ChunkBatchWriterTest {

    private static final String BAD_BYTES = "ERROR: invalid byte sequence for encoding \"UTF8\": 0x00";

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final ChunkBatchWriter writer = new ChunkBatchWriter(vectorStore);

    private static Document chunk(String path) {
        return new Document("text of " + path, Map.of("filePath", path));
    }

    /** Postgres rejecting bad content: SQL state class 22 (data exception), wrapped like Spring does it. */
    private static RuntimeException rejected() {
        return new DataIntegrityViolationException("insert failed", new SQLException(BAD_BYTES, "22021"));
    }

    @Test
    void goodBatchIsWrittenInOneCall() {
        Map<String, String> failed = writer.write(List.of(chunk("a.java"), chunk("b.java")));

        assertTrue(failed.isEmpty());
        verify(vectorStore, times(1)).add(anyList());
    }

    @Test
    void oneBadChunkOnlySkipsItsFileAndTheRestIsStored() {
        doAnswer(invocation -> {
            List<Document> docs = invocation.getArgument(0);
            if (docs.stream().anyMatch(doc -> "bad.sql".equals(doc.getMetadata().get("filePath")))) {
                throw rejected();
            }
            return null;
        }).when(vectorStore).add(anyList());

        Map<String, String> failed = writer.write(List.of(chunk("a.java"), chunk("bad.sql"), chunk("b.java")));

        assertEquals(1, failed.size());
        assertTrue(failed.get("bad.sql").contains("0x00"));
        verify(vectorStore, times(4)).add(anyList()); // the batch, then each of the 3 chunks alone
    }

    @Test
    void unreachableOllamaFailsTheRunWithoutRetrying() {
        ResourceAccessException down = new ResourceAccessException("I/O error: Connection refused");
        doThrow(down).when(vectorStore).add(anyList());

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> writer.write(List.of(chunk("a.java"))));

        assertSame(down, thrown);
        verify(vectorStore, times(1)).add(anyList());
    }

    @Test
    void whenChunksOfSeveralFilesAllFailTheStoreIsBlamedNotTheFiles() {
        RuntimeException broken = new IllegalStateException("embedding model returned an error");
        doThrow(broken).when(vectorStore).add(anyList());

        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> writer.write(List.of(chunk("a.java"), chunk("b.java"))));

        assertSame(broken, thrown);
    }

    @Test
    void whenAllChunksOfOneFileFailOnlyThatFileIsSkipped() {
        doThrow(rejected()).when(vectorStore).add(anyList());

        Map<String, String> failed = writer.write(List.of(chunk("dump.sql"), chunk("dump.sql")));

        assertEquals(List.of("dump.sql"), List.copyOf(failed.keySet()));
    }

    @Test
    void emptyBatchDoesNothing() {
        assertTrue(writer.write(List.of()).isEmpty());
        verify(vectorStore, times(0)).add(anyList());
    }

    @Test
    void classifiesStoreOutagesSeparatelyFromBadContent() {
        assertTrue(ChunkBatchWriter.isStoreUnavailable(new ResourceAccessException("Connection refused")));
        assertTrue(ChunkBatchWriter.isStoreUnavailable(new CannotGetJdbcConnectionException("no connection")));
        assertTrue(ChunkBatchWriter.isStoreUnavailable(
                new RuntimeException(new SQLException("connection lost", "08006"))));

        assertFalse(ChunkBatchWriter.isStoreUnavailable(rejected()));
        assertFalse(ChunkBatchWriter.isStoreUnavailable(
                new RuntimeException(new SQLException("NaN not allowed in vector", "22000"))));
    }

    @Test
    void reasonIsTheFirstLineOfTheDeepestCause() {
        RuntimeException error = new DataIntegrityViolationException("outer",
                new SQLException(BAD_BYTES + "\n  Where: COPY vector_store", "22021"));

        assertEquals(BAD_BYTES, ChunkBatchWriter.reason(error));
    }
}
