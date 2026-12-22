package com.parasparte12.javaproject.services.indexing;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.parasparte12.javaproject.services.ai.RagSettings;

/**
 * Small SQL helpers for the chunks of one repository in Spring AI's pgvector table.
 *
 * <p>Spring AI's {@code VectorStore} can only delete by filter, and its filter cannot say
 * "run id is different from X". Plain SQL on the {@code metadata} JSON column can.
 * Chunks without a run id come from indexes built before run ids existed.
 */
@Component
public class VectorChunkStore {

    private static final Pattern SAFE_TABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private static final String REPO = "metadata->>'" + RagSettings.METADATA_REPO_ID + "'";
    private static final String RUN = "metadata->>'" + RagSettings.METADATA_RUN_ID + "'";

    private final JdbcTemplate jdbcTemplate;
    private final String table;

    public VectorChunkStore(JdbcTemplate jdbcTemplate,
                            @Value("${spring.ai.vectorstore.pgvector.table-name:vector_store}") String table) {
        if (!SAFE_TABLE_NAME.matcher(table).matches()) {
            throw new IllegalArgumentException("Invalid vector store table name: " + table);
        }
        this.jdbcTemplate = jdbcTemplate;
        this.table = table;
    }

    /** Deletes the chunks created by one run (used when that run failed). */
    public int deleteRun(UUID repoId, String runId) {
        return jdbcTemplate.update(
                "DELETE FROM " + table + " WHERE " + REPO + " = ? AND " + RUN + " = ?",
                repoId.toString(), runId);
    }

    /** Deletes every chunk of the repository except those of {@code keepRunId}, including old untagged ones. */
    public int deleteAllExcept(UUID repoId, String keepRunId) {
        return jdbcTemplate.update(
                "DELETE FROM " + table + " WHERE " + REPO + " = ? AND coalesce(" + RUN + ", '') <> ?",
                repoId.toString(), keepRunId);
    }

    /**
     * Deletes chunks left behind by unfinished runs: chunks that have a run id which is not the active one.
     * Untagged chunks are kept, because they may be the repository's only working index.
     */
    public int deleteUnfinishedRuns(UUID repoId, String activeRunId) {
        return jdbcTemplate.update(
                "DELETE FROM " + table + " WHERE " + REPO + " = ? AND " + RUN + " IS NOT NULL AND " + RUN + " <> ?",
                repoId.toString(), activeRunId == null ? "" : activeRunId);
    }

    /** Deletes the chunks of the given files in one run (used by a sync for changed and removed files). */
    public int deleteFilesInRun(UUID repoId, String runId, Collection<String> filePaths) {
        if (filePaths.isEmpty()) {
            return 0;
        }
        List<Object[]> args = filePaths.stream()
                .map(path -> new Object[] { repoId.toString(), runId, path })
                .toList();
        int[] counts = jdbcTemplate.batchUpdate(
                "DELETE FROM " + table + " WHERE " + REPO + " = ? AND " + RUN + " = ? AND metadata->>'filePath' = ?",
                args);
        int total = 0;
        for (int count : counts) {
            total += Math.max(count, 0);
        }
        return total;
    }

    /**
     * Moves all chunks of one run to another run id. A sync writes its chunks under its own run id,
     * so they stay invisible until this call makes them part of the live run.
     * The metadata column is {@code json}, so the value is changed through {@code jsonb} and cast back.
     */
    public int moveRun(UUID repoId, String fromRunId, String toRunId) {
        return jdbcTemplate.update(
                "UPDATE " + table + " SET metadata = jsonb_set(metadata::jsonb, '{" + RagSettings.METADATA_RUN_ID
                        + "}', to_jsonb(?::text))::json WHERE " + REPO + " = ? AND " + RUN + " = ?",
                toRunId, repoId.toString(), fromRunId);
    }

    /** Distinct file paths in one run (a null run id means the old untagged chunks), sorted. */
    public List<String> listFilePaths(UUID repoId, String runId) {
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT metadata->>'filePath' AS path FROM " + table + " WHERE " + REPO
                        + " = ? AND coalesce(" + RUN + ", '') = ? ORDER BY path",
                String.class, repoId.toString(), runId == null ? "" : runId);
    }

    /** Counts the chunks of one run; a null run id counts the old untagged chunks. */
    public int countRun(UUID repoId, String runId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE " + REPO + " = ? AND coalesce(" + RUN + ", '') = ?",
                Integer.class, repoId.toString(), runId == null ? "" : runId);
        return count == null ? 0 : count;
    }
}
