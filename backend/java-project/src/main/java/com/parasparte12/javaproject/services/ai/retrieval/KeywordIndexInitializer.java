package com.parasparte12.javaproject.services.ai.retrieval;

import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Creates the full-text index used by {@link KeywordSearch}. There is no Flyway in this project, so it runs
 * once the application is ready, which is after Spring AI has created the vector table.
 * "IF NOT EXISTS" makes it a no-op on every later start. A failure only logs a warning:
 * keyword search then still works, just without the index.
 */
@Component
@Slf4j
public class KeywordIndexInitializer {

    private static final Pattern SAFE_TABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final JdbcTemplate jdbcTemplate;
    private final String table;

    public KeywordIndexInitializer(JdbcTemplate jdbcTemplate,
                                   @Value("${spring.ai.vectorstore.pgvector.table-name:vector_store}") String table) {
        this.jdbcTemplate = jdbcTemplate;
        this.table = table;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void createIndex() {
        if (!SAFE_TABLE_NAME.matcher(table).matches()) {
            log.warn("Keyword search index not created: invalid table name {}", table);
            return;
        }
        try {
            String found = jdbcTemplate.queryForObject("SELECT to_regclass(?)::text", String.class, table);
            if (found == null) {
                log.warn("Keyword search index not created: table {} does not exist yet", table);
                return;
            }
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS " + table + "_content_fts_idx ON " + table
                    + " USING gin (" + KeywordSearch.TS_VECTOR + ")");
            log.info("Keyword search index on {} is ready", table);
        } catch (Exception ex) {
            log.warn("Could not create the keyword search index: {}", ex.getMessage());
        }
    }
}
