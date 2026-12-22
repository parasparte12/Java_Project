package com.parasparte12.javaproject.services.indexing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.parasparte12.javaproject.services.ai.RagSettings;

/**
 * Turns one source file into vector-store documents.
 *
 * <p>Each document starts with a header such as {@code // File: src/App.java (lines 10-40)}
 * so the model can cite exact line ranges, and the same range is stored in the metadata.
 */
@Component
public class CodeChunker {

    private final LineChunker lineChunker = new LineChunker();
    private final CodeFileFilter fileFilter;
    private final int chunkSize;
    private final int chunkOverlap;

    public CodeChunker(@Value("${app.indexing.chunk-size:800}") int chunkSize,
                       @Value("${app.indexing.chunk-overlap:100}") int chunkOverlap,
                       CodeFileFilter fileFilter) {
        this.fileFilter = fileFilter;
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    /**
     * @param runId id of the indexing run, stored on every chunk so a new run can
     *              replace the old chunks only after it has finished successfully
     */
    public List<Document> chunkFile(String repoId, String runId, String filePath, String content) {
        String language = fileFilter.detectLanguage(filePath);
        List<LineChunker.Chunk> chunks = lineChunker.split(content, chunkSize, chunkOverlap);

        List<Document> documents = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            LineChunker.Chunk chunk = chunks.get(i);
            String header = "// File: %s (lines %d-%d)\n".formatted(filePath, chunk.startLine(), chunk.endLine());
            documents.add(new Document(header + chunk.text(), metadata(repoId, runId, filePath, language, i, chunk)));
        }
        return documents;
    }

    private static Map<String, Object> metadata(String repoId, String runId, String filePath, String language,
                                                int chunkIndex, LineChunker.Chunk chunk) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put(RagSettings.METADATA_REPO_ID, repoId);
        metadata.put(RagSettings.METADATA_RUN_ID, runId);
        metadata.put("filePath", filePath);
        metadata.put("language", language);
        metadata.put("chunkIndex", chunkIndex);
        metadata.put("startLine", chunk.startLine());
        metadata.put("endLine", chunk.endLine());
        return metadata;
    }
}
