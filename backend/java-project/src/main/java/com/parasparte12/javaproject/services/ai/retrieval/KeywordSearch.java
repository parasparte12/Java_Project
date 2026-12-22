package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import com.parasparte12.javaproject.entity.Repository;
import com.parasparte12.javaproject.services.ai.RagSettings;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keyword search over the chunk text in pgvector's table, with Postgres full-text search.
 *
 * <p>Uses the 'simple' text search configuration: words are lower-cased but not stemmed and no stop words
 * are removed, which suits code (identifiers must stay intact). The GIN index that makes this fast is
 * created by {@link KeywordIndexInitializer} with exactly the same expression.
 */
@Component
@Slf4j
public class KeywordSearch {

    static final String TS_VECTOR = "to_tsvector('simple', content)";

    private static final Pattern SAFE_TABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final String REPO = "metadata->>'" + RagSettings.METADATA_REPO_ID + "'";
    private static final String RUN = "metadata->>'" + RagSettings.METADATA_RUN_ID + "'";
    private static final TypeReference<Map<String, Object>> METADATA_TYPE = new TypeReference<>() {
    };

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final String table;

    public KeywordSearch(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper,
                         @Value("${spring.ai.vectorstore.pgvector.table-name:vector_store}") String table) {
        if (!SAFE_TABLE_NAME.matcher(table).matches()) {
            throw new IllegalArgumentException("Invalid vector store table name: " + table);
        }
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
        this.table = table;
    }

    /**
     * Chunks of the repository's active index that contain any of the question's terms, best text match first.
     * Returns an empty list when the question has no usable terms or the query fails (chat keeps working).
     */
    public List<Document> search(Repository repo, QueryTerms terms, int limit) {
        String tsQuery = terms.toTsQuery();
        if (tsQuery.isBlank()) {
            return List.of();
        }
        String sql = "SELECT id::text AS id, content, metadata::text AS metadata FROM " + table
                + " WHERE " + REPO + " = ? AND coalesce(" + RUN + ", '') = ?"
                + " AND " + TS_VECTOR + " @@ to_tsquery('simple', ?)"
                + " ORDER BY ts_rank_cd(" + TS_VECTOR + ", to_tsquery('simple', ?)) DESC LIMIT ?";
        try {
            return jdbcTemplate.query(sql, documentMapper(),
                    repo.getId().toString(), activeRun(repo), tsQuery, tsQuery, limit);
        } catch (Exception ex) {
            log.warn("Keyword search failed, using vector search only: {}", ex.getMessage());
            return List.of();
        }
    }

    /** The first chunks of the root README (README.md, README.rst, ...), in file order. */
    public List<Document> rootReadmeChunks(Repository repo, int limit) {
        String sql = "SELECT id::text AS id, content, metadata::text AS metadata FROM " + table
                + " WHERE " + REPO + " = ? AND coalesce(" + RUN + ", '') = ?"
                + " AND lower(metadata->>'filePath') LIKE 'readme%' AND metadata->>'filePath' NOT LIKE '%/%'"
                + " ORDER BY metadata->>'filePath', coalesce((metadata->>'chunkIndex')::int, 0) LIMIT ?";
        try {
            return jdbcTemplate.query(sql, documentMapper(), repo.getId().toString(), activeRun(repo), limit);
        } catch (Exception ex) {
            log.warn("README lookup failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private static String activeRun(Repository repo) {
        return repo.getActiveIndexRunId() == null ? "" : repo.getActiveIndexRunId();
    }

    private RowMapper<Document> documentMapper() {
        return (rs, rowNum) -> new Document(
                rs.getString("id"),
                rs.getString("content"),
                jsonMapper.readValue(rs.getString("metadata"), METADATA_TYPE));
    }
}
